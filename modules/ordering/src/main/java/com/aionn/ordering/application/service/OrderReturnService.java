package com.aionn.ordering.application.service;

import com.aionn.ordering.domain.valueobject.ReturnReasonType;
import com.aionn.ordering.domain.valueobject.ReturnRefundStatus;
import com.aionn.ordering.domain.valueobject.ReturnStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Map;

import com.aionn.ordering.application.dto.returns.command.ApproveReturnCommand;
import com.aionn.ordering.application.dto.returns.command.ConfirmItemReceivedCommand;
import com.aionn.ordering.application.dto.returns.command.RejectReturnCommand;
import com.aionn.ordering.application.dto.returns.command.RequestReturnCommand;
import com.aionn.ordering.application.dto.returns.result.ReturnAnalyticsResult;
import com.aionn.ordering.application.port.out.OrderPersistencePort;
import com.aionn.ordering.application.port.out.OrderReturnItemPersistencePort;
import com.aionn.ordering.application.port.out.OrderReturnPersistencePort;
import com.aionn.ordering.application.port.out.PaymentGateway;
import com.aionn.ordering.application.policy.OrderDefaultsPolicy;
import com.aionn.ordering.application.policy.OrderingAnalyticsPolicy;
import com.aionn.ordering.application.policy.RefundRetryPolicy;
import com.aionn.ordering.application.policy.ReturnWindowPolicy;
import com.aionn.ordering.domain.exception.OrderingErrorCode;
import com.aionn.ordering.domain.exception.OrderingException;
import com.aionn.ordering.domain.model.Order;
import com.aionn.ordering.domain.model.OrderItem;
import com.aionn.ordering.domain.model.OrderReturn;
import com.aionn.ordering.domain.valueobject.OrderStatus;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.sharedkernel.domain.vo.Money;
import com.aionn.contracts.port.catalog.MerchantQueryPort;
import com.aionn.contracts.port.inventory.InventoryRestockPort;
import com.aionn.sharedkernel.util.IdGenerator;
import com.aionn.sharedkernel.util.RetryBackoff;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class OrderReturnService {

    private static final String RETURN_REFUND_REASON = "return refund";

    private final OrderPersistencePort orderPersistencePort;
    private final OrderReturnPersistencePort orderReturnPersistencePort;
    private final OrderReturnItemPersistencePort orderReturnItemPersistencePort;
    private final EventPublisher eventPublisher;
    private final MerchantQueryPort merchantQueryPort;
    private final ReturnWindowPolicy returnWindowPolicy;
    private final RefundRetryPolicy refundRetryPolicy;
    private final OrderDefaultsPolicy orderDefaultsPolicy;
    private final OrderingAnalyticsPolicy analyticsPolicy;
    private final PaymentGateway paymentGateway;
    private final InventoryRestockPort inventoryRestockPort;
    private final OrderReturnOrchestrator returnOrchestrator;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public OrderReturn requestReturn(RequestReturnCommand command) {
        Order order = orderPersistencePort.findById(command.orderId())
                .orElseThrow(() -> new OrderingException(OrderingErrorCode.ORDER_NOT_FOUND));
        if (!order.getUserId().equals(command.userId())) {
            throw new OrderingException(OrderingErrorCode.ORDER_FORBIDDEN);
        }
        if (order.getStatus() != OrderStatus.COMPLETED) {
            throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                    "Returns are only allowed on COMPLETED orders");
        }
        Instant completedAt = Objects.requireNonNull(order.getCompletedAt(),
                "completed order must have a completedAt timestamp");
        Instant now = clock.instant();
        if (!returnWindowPolicy.isWithinWindow(completedAt, now)) {
            throw new OrderingException(OrderingErrorCode.ORDER_RETURN_WINDOW_EXPIRED);
        }
        if (orderReturnPersistencePort.hasActiveReturn(order.getOrderId())) {
            throw new OrderingException(OrderingErrorCode.RETURN_INVALID_STATE,
                    "This order already has an active return request");
        }
        if (command.items() == null || command.items().isEmpty()) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "Select at least one item to return");
        }
        ReturnReasonType reasonType = command.reasonType();
        if (reasonType == null) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "Return reason type is required");
        }
        if (command.evidenceUrl() == null || command.evidenceUrl().isBlank()) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "Evidence image is required for this return reason");
        }
        OrderReturn r = OrderReturn.request(IdGenerator.ulid(), order.getOrderId(),
                order.getUserId(), order.getMerchantId(), reasonType, command.reason(),
                command.evidenceUrl(), now);
        OrderReturn saved = orderReturnPersistencePort.save(r);
        java.math.BigDecimal selectedTotal = saveSelectedItems(saved.getReturnId(), order, command.items());
        if (selectedTotal.signum() > 0) {
            saved.attachExpectedRefund(Money.of(selectedTotal, order.getTotalAmount().currency()));
            saved = orderReturnPersistencePort.save(saved);
        }
        eventPublisher.publish(saved.pullEvents());
        return saved;
    }

    private java.math.BigDecimal saveSelectedItems(String returnId, Order order,
            java.util.List<RequestReturnCommand.Item> requested) {
        if (requested == null || requested.isEmpty()) {
            return java.math.BigDecimal.ZERO;
        }
        java.util.Map<String, OrderItem> orderItems = order.items().stream()
                .collect(java.util.stream.Collectors.toMap(OrderItem::skuId, item -> item));
        java.util.Map<String, Integer> alreadyReturned = orderReturnItemPersistencePort
                .returnedQuantities(order.getOrderId());
        java.util.Set<String> seen = new java.util.HashSet<>();
        java.util.List<OrderReturnItemPersistencePort.Item> items = new java.util.ArrayList<>();
        for (RequestReturnCommand.Item line : requested) {
            if (line == null || line.skuId() == null || line.skuId().isBlank() || line.qty() <= 0) {
                throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                        "Return items require a skuId and a positive quantity");
            }
            if (!seen.add(line.skuId())) {
                throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                        "Duplicate return item: " + line.skuId());
            }
            OrderItem ordered = orderItems.get(line.skuId());
            if (ordered == null) {
                throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                        "Item is not part of this order: " + line.skuId());
            }
            int previouslyReturned = alreadyReturned.getOrDefault(line.skuId(), 0);
            if ((long) previouslyReturned + line.qty() > ordered.qty()) {
                throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                        "Return quantity exceeds the remaining returnable quantity for " + line.skuId());
            }
            java.math.BigDecimal unit = ordered.unitPrice().amount();
            items.add(new OrderReturnItemPersistencePort.Item(
                    line.skuId(), line.qty(), unit,
                    unit.multiply(java.math.BigDecimal.valueOf(line.qty()))));
        }
        orderReturnItemPersistencePort.saveAll(returnId, items);
        return items.stream()
                .map(OrderReturnItemPersistencePort.Item::refundAmount)
                .filter(java.util.Objects::nonNull)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OrderReturn approve(ApproveReturnCommand command) {
        OrderReturn saved = transactionTemplate.execute(status -> {
            OrderReturn r = ownedByOwner(command.returnId(), command.ownerId());
            Order order = orderPersistencePort.findById(r.getOrderId())
                    .orElseThrow(() -> new OrderingException(OrderingErrorCode.ORDER_NOT_FOUND));
            String currency = command.currency() == null
                    ? order.getTotalAmount().currency()
                    : command.currency();
            if (!currency.equalsIgnoreCase(order.getTotalAmount().currency())) {
                throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                        "Refund currency must match the order currency");
            }
            if (r.getStatus() == ReturnStatus.APPROVED) {
                Money requested = command.refundAmount() == null
                        ? r.getRefundAmount()
                        : Money.of(command.refundAmount(), currency);
                ensureSameApproval(r, requested,
                        effectiveReturnWarehouse(command.returnWarehouseId(), r, order));
                returnOrchestrator.scheduleReturnPickup(r);
                return r;
            }
            Money refundAmount = resolveRefundAmount(r, order, command.refundAmount(), currency);
            r.approve(refundAmount,
                    effectiveReturnWarehouse(command.returnWarehouseId(), r, order),
                    clock.instant());
            OrderReturn persisted = orderReturnPersistencePort.save(r);
            eventPublisher.publish(r.pullEvents());
            returnOrchestrator.scheduleReturnPickup(persisted);
            return persisted;
        });
        returnOrchestrator.executeReturnPickup(saved.getReturnId());
        return saved;
    }

    public OrderReturn reject(RejectReturnCommand command) {
        OrderReturn r = ownedByOwner(command.returnId(), command.ownerId());
        r.reject(command.reason(), clock.instant());
        OrderReturn saved = orderReturnPersistencePort.save(r);
        eventPublisher.publish(r.pullEvents());
        return saved;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OrderReturn cancelReturn(String returnId, String userId) {
        OrderReturn saved = transactionTemplate.execute(status -> {
            OrderReturn r = orderReturnPersistencePort.findById(returnId)
                    .orElseThrow(() -> new OrderingException(OrderingErrorCode.RETURN_NOT_FOUND));
            if (!r.getUserId().equals(userId)) {
                throw new OrderingException(OrderingErrorCode.RETURN_NOT_FOUND);
            }
            r.cancel(clock.instant());
            OrderReturn persisted = orderReturnPersistencePort.save(r);
            eventPublisher.publish(r.pullEvents());
            return persisted;
        });
        return saved;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OrderReturn confirmItemReceived(ConfirmItemReceivedCommand command) {
        OrderReturn saved = transactionTemplate.execute(status -> {
            OrderReturn r = ownedByOwner(command.returnId(), command.ownerId());
            r.confirmReceived(command.itemCondition(), clock.instant());
            OrderReturn persisted = orderReturnPersistencePort.save(r);
            eventPublisher.publish(r.pullEvents());
            return persisted;
        });
        restockReturnedItems(saved);
        return attemptRefund(saved.getReturnId(), RETURN_REFUND_REASON, false);
    }

    @Transactional(readOnly = true)
    public OrderReturn getForRequester(String returnId, String requesterUserId) {
        OrderReturn r = orderReturnPersistencePort.findById(returnId)
                .orElseThrow(() -> new OrderingException(OrderingErrorCode.RETURN_NOT_FOUND));
        if (r.getUserId().equals(requesterUserId)) {
            return r;
        }
        String requesterMerchantId = merchantQueryPort.findMerchantIdByOwnerId(requesterUserId).orElse(null);
        if (requesterMerchantId != null && requesterMerchantId.equals(r.getMerchantId())) {
            return r;
        }
        throw new OrderingException(OrderingErrorCode.ORDER_FORBIDDEN);
    }

    @Transactional(readOnly = true)
    public List<OrderReturnItemPersistencePort.Item> listSelectedItems(String returnId,
            String requesterUserId) {
        getForRequester(returnId, requesterUserId);
        return orderReturnItemPersistencePort.findByReturnId(returnId);
    }

    @Transactional(readOnly = true)
    public List<OrderReturn> listMine(String userId, int limit) {
        return orderReturnPersistencePort.findByUserId(userId, limit);
    }

    @Transactional(readOnly = true)
    public List<OrderReturn> listMerchant(String merchantId, int limit) {
        return orderReturnPersistencePort.findByMerchantId(merchantId, limit);
    }

    @Transactional(readOnly = true)
    public Optional<Order> findOrderForReturn(OrderReturn orderReturn) {
        return orderPersistencePort.findById(orderReturn.getOrderId());
    }

    public record ReturnPage(List<OrderReturn> content, long totalElements) {
    }

    @Transactional(readOnly = true)
    public ReturnPage pageMerchant(String merchantId, int page, int limit) {
        return new ReturnPage(
                orderReturnPersistencePort.findByMerchantId(merchantId, page, limit),
                orderReturnPersistencePort.countByMerchantId(merchantId));
    }

    @Transactional(readOnly = true)
    public ReturnPage searchMerchantPage(
            String merchantId,
            String status,
            String reasonType,
            String search,
            int page,
            int limit) {
        return new ReturnPage(
                orderReturnPersistencePort.searchByMerchant(merchantId, status, reasonType, search, page, limit),
                orderReturnPersistencePort.countSearchByMerchant(merchantId, status, reasonType, search));
    }

    @Transactional(readOnly = true)
    public java.util.Map<String, Long> countMerchantReturnsByStatus(String merchantId) {
        return orderReturnPersistencePort.countByMerchantGroupByStatus(merchantId).stream()
                .collect(java.util.stream.Collectors.toMap(
                        OrderReturnPersistencePort.ReturnStatusCount::status,
                        OrderReturnPersistencePort.ReturnStatusCount::count));
    }

    @Transactional(readOnly = true)
    public OrderReturnPersistencePort.ReturnSummary summarizeMerchant(
            String merchantId, Instant from, Instant to) {
        return orderReturnPersistencePort.summarizeByMerchant(merchantId, from, to);
    }

    @Transactional(readOnly = true)
    public List<OrderReturn> adminListByStatus(
            ReturnStatus status, int limit) {
        return orderReturnPersistencePort.findByStatus(status, limit);
    }

    @Transactional(readOnly = true)
    public OrderReturn adminGet(String returnId) {
        return orderReturnPersistencePort.findById(returnId)
                .orElseThrow(() -> new OrderingException(OrderingErrorCode.RETURN_NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public ReturnAnalyticsResult adminAnalytics(LocalDate from, LocalDate to) {
        ZoneId zone = analyticsPolicy.zone();
        LocalDate safeTo = to == null ? clock.instant().atZone(zone).toLocalDate() : to;
        LocalDate safeFrom = from == null
                ? safeTo.minusDays(analyticsPolicy.platformDefaultRangeDays() - 1L)
                : from;
        if (safeFrom.isAfter(safeTo)) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT);
        }
        Instant start = safeFrom.atStartOfDay(zone).toInstant();
        Instant end = safeTo.plusDays(1).atStartOfDay(zone).toInstant();

        var rows = orderReturnPersistencePort.findReturnAnalyticsRows(start, end);
        long completedOrders = orderReturnPersistencePort.countCompletedOrdersBetween(start, end);

        Map<String, Long> byStatus = new LinkedHashMap<>();
        Map<String, Long> byReason = new LinkedHashMap<>();
        Map<String, Long> byReasonType = new LinkedHashMap<>();
        BigDecimal refundTotal = BigDecimal.ZERO;
        String currency = orderDefaultsPolicy.defaultCurrency();
        for (var row : rows) {
            byStatus.merge(row.status(), 1L, Long::sum);
            String reason = (row.reason() == null || row.reason().isBlank()) ? "UNKNOWN" : row.reason();
            byReason.merge(reason, 1L, Long::sum);
            String reasonType = (row.reasonType() == null || row.reasonType().isBlank())
                    ? "OTHER"
                    : row.reasonType();
            byReasonType.merge(reasonType, 1L, Long::sum);
            if (row.refundAmount() != null) {
                refundTotal = refundTotal.add(row.refundAmount());
                if (row.refundCurrency() != null && !row.refundCurrency().isBlank()) {
                    currency = row.refundCurrency();
                }
            }
        }
        double returnRate = completedOrders == 0 ? 0.0 : (double) rows.size() / completedOrders;
        var statusList = byStatus.entrySet().stream()
                .map(e -> new ReturnAnalyticsResult.StatusCount(e.getKey(), e.getValue()))
                .toList();
        var reasonList = byReason.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .map(e -> new ReturnAnalyticsResult.ReasonCount(e.getKey(), e.getValue()))
                .toList();
        var reasonTypeList = byReasonType.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .map(e -> new ReturnAnalyticsResult.ReasonTypeCount(e.getKey(), e.getValue()))
                .toList();
        return new ReturnAnalyticsResult(safeFrom, safeTo, rows.size(), completedOrders,
                returnRate, refundTotal, currency, statusList, reasonList, reasonTypeList);
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OrderReturn adminApprove(String returnId, BigDecimal refundAmount,
            String currency, String returnWarehouseId) {
        OrderReturn saved = transactionTemplate.execute(
                status -> approveReturn(returnId, refundAmount, currency, returnWarehouseId));
        returnOrchestrator.executeReturnPickup(saved.getReturnId());
        return saved;
    }

    private OrderReturn approveReturn(String returnId, BigDecimal refundAmount,
            String currency, String returnWarehouseId) {
        OrderReturn r = orderReturnPersistencePort.findById(returnId)
                .orElseThrow(() -> new OrderingException(OrderingErrorCode.RETURN_NOT_FOUND));
        Order order = orderPersistencePort.findById(r.getOrderId()).orElse(null);
        String effectiveCurrency = resolveCurrency(order, currency);
        if (order != null && !effectiveCurrency.equalsIgnoreCase(order.getTotalAmount().currency())) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "Refund currency must match the order currency");
        }
        if (r.getStatus() == ReturnStatus.APPROVED) {
            Money requested = refundAmount == null
                    ? r.getRefundAmount()
                    : Money.of(refundAmount, effectiveCurrency);
            ensureSameApproval(r, requested,
                    effectiveReturnWarehouse(returnWarehouseId, r, order));
            returnOrchestrator.scheduleReturnPickup(r);
            return r;
        }
        Money refund = resolveApprovedRefund(r, order, refundAmount, effectiveCurrency);
        r.approve(refund, effectiveReturnWarehouse(returnWarehouseId, r, order), clock.instant());
        OrderReturn persisted = orderReturnPersistencePort.save(r);
        eventPublisher.publish(r.pullEvents());
        returnOrchestrator.scheduleReturnPickup(persisted);
        return persisted;
    }

    private String effectiveReturnWarehouse(String requested, OrderReturn r, Order order) {
        if (requested != null && !requested.isBlank()) {
            return requested;
        }
        if (order == null) {
            return null;
        }
        List<String> skus = orderReturnItemPersistencePort.findByReturnId(r.getReturnId()).stream()
                .map(OrderReturnItemPersistencePort.Item::skuId)
                .toList();
        return order.getItems().stream()
                .filter(item -> skus.isEmpty() || skus.contains(item.skuId()))
                .map(OrderItem::warehouseId)
                .filter(id -> id != null && !id.isBlank())
                .findFirst()
                .orElse(null);
    }

    private String resolveCurrency(Order order, String currency) {
        if (currency != null) {
            return currency;
        }
        if (order != null) {
            return order.getTotalAmount().currency();
        }
        return orderDefaultsPolicy.defaultCurrency();
    }

    private Money resolveApprovedRefund(OrderReturn r, Order order, BigDecimal refundAmount,
            String effectiveCurrency) {
        if (order != null) {
            return resolveRefundAmount(r, order, refundAmount, effectiveCurrency);
        }
        if (refundAmount == null) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "refundAmount is required when the order is missing");
        }
        return Money.of(refundAmount, effectiveCurrency);
    }

    private Money resolveRefundAmount(OrderReturn r, Order order, BigDecimal requested, String currency) {
        List<OrderReturnItemPersistencePort.Item> items = orderReturnItemPersistencePort
                .findByReturnId(r.getReturnId());
        BigDecimal selectedTotal = items == null ? BigDecimal.ZERO
                : items.stream()
                        .map(OrderReturnItemPersistencePort.Item::refundAmount)
                        .filter(Objects::nonNull)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal amount = requested;
        if (amount == null) {
            amount = selectedTotal.signum() > 0 ? selectedTotal : order.getTotalAmount().amount();
        }
        if (amount.signum() < 0) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "Refund amount must not be negative");
        }
        if (selectedTotal.signum() > 0 && amount.compareTo(selectedTotal) > 0) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "Refund amount exceeds the selected return items");
        }
        BigDecimal paidGoods = order.getTotalAmount().amount();
        if (order.getShippingFee() != null) {
            paidGoods = paidGoods.subtract(order.getShippingFee().amount());
        }
        if (paidGoods.signum() < 0) {
            paidGoods = BigDecimal.ZERO;
        }
        if (amount.compareTo(paidGoods) > 0) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "Refund amount exceeds the paid goods value");
        }
        return Money.of(amount, currency);
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OrderReturn retryRefund(String returnId) {
        return attemptRefund(returnId, RETURN_REFUND_REASON, false);
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OrderReturn adminRetryRefund(String returnId) {
        return attemptRefund(returnId, RETURN_REFUND_REASON, true);
    }

    private OrderReturn attemptRefund(String returnId, String reason, boolean ignoreMaxAttempts) {
        OrderReturn r = transactionTemplate.execute(status -> orderReturnPersistencePort.findById(returnId)
                .orElseThrow(() -> new OrderingException(OrderingErrorCode.RETURN_NOT_FOUND)));
        // Refunds are only allowed after the merchant has received the goods.
        if (r.getStatus() != ReturnStatus.ITEM_RECEIVED) {
            return r;
        }
        if (!ignoreMaxAttempts && !r.refundCanBeAttempted(clock.instant(), refundRetryPolicy.maxAttempts())) {
            return r;
        }
        if (r.getRefundAmount() == null) {
            return r;
        }
        RefundRequest refund = transactionTemplate.execute(status -> orderPersistencePort.findById(r.getOrderId())
                .filter(order -> order.getPaymentId() != null)
                .map(order -> new RefundRequest(order.getPaymentId(), r.getRefundAmount().amount(),
                        r.getRefundAmount().currency(), reason))
                .orElse(null));
        if (refund == null) {
            return markRefunded(returnId);
        }
        try {
            paymentGateway.refund(refund.paymentId(), refund.amount(), refund.currency(), refund.reason(),
                    "return:" + r.getReturnId() + ":refund");
            return markRefunded(returnId);
        } catch (RuntimeException ex) {
            log.error("Refund for return {} (order {}) failed", r.getReturnId(), r.getOrderId(), ex);
            return markRefundFailed(returnId, ex);
        }
    }

    private OrderReturn markRefunded(String returnId) {
        return transactionTemplate.execute(status -> {
            OrderReturn current = orderReturnPersistencePort.findById(returnId)
                    .orElseThrow(() -> new OrderingException(OrderingErrorCode.RETURN_NOT_FOUND));
            if (current.getRefundStatus() == ReturnRefundStatus.REFUNDED) {
                return current;
            }
            current.markRefunded(clock.instant());
            return orderReturnPersistencePort.save(current);
        });
    }

    private OrderReturn markRefundFailed(String returnId, RuntimeException failure) {
        return transactionTemplate.execute(status -> {
            OrderReturn current = orderReturnPersistencePort.findById(returnId)
                    .orElseThrow(() -> new OrderingException(OrderingErrorCode.RETURN_NOT_FOUND));
            long delaySeconds = RetryBackoff.seconds(current.getRefundAttempts());
            current.markRefundFailed(failure.getMessage(), clock.instant().plusSeconds(delaySeconds));
            return orderReturnPersistencePort.save(current);
        });
    }

    private record RefundRequest(String paymentId, BigDecimal amount, String currency, String reason) {
    }

    private void ensureSameApproval(OrderReturn existing, Money refund, String warehouseId) {
        boolean sameRefund = existing.getRefundAmount() != null && refund != null
                && existing.getRefundAmount().amount().compareTo(refund.amount()) == 0
                && existing.getRefundAmount().currency().equalsIgnoreCase(refund.currency());
        if (!sameRefund || !Objects.equals(existing.getReturnWarehouseId(), warehouseId)) {
            throw new OrderingException(OrderingErrorCode.RETURN_INVALID_STATE,
                    "Approved return cannot be retried with different refund details");
        }
    }

    public OrderReturn adminReject(String returnId, String reason) {
        OrderReturn r = orderReturnPersistencePort.findById(returnId)
                .orElseThrow(() -> new OrderingException(OrderingErrorCode.RETURN_NOT_FOUND));
        r.reject(reason, clock.instant());
        OrderReturn saved = orderReturnPersistencePort.save(r);
        eventPublisher.publish(r.pullEvents());
        return saved;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OrderReturn adminConfirmItemReceived(String returnId, String itemCondition) {
        OrderReturn saved = transactionTemplate.execute(status -> {
            OrderReturn r = orderReturnPersistencePort.findById(returnId)
                    .orElseThrow(() -> new OrderingException(OrderingErrorCode.RETURN_NOT_FOUND));
            r.confirmReceived(itemCondition, clock.instant());
            OrderReturn persisted = orderReturnPersistencePort.save(r);
            eventPublisher.publish(r.pullEvents());
            return persisted;
        });
        restockReturnedItems(saved);
        return attemptRefund(saved.getReturnId(), RETURN_REFUND_REASON, false);
    }

    private void restockReturnedItems(OrderReturn r) {
        if (r.getReturnWarehouseId() == null || r.getReturnWarehouseId().isBlank()) {
            log.warn("Return {} has no warehouse; skipping automatic restock", r.getReturnId());
            return;
        }
        List<OrderReturnItemPersistencePort.Item> items =
                orderReturnItemPersistencePort.findByReturnId(r.getReturnId());
        if (items.isEmpty()) {
            return;
        }
        String ownerId = merchantQueryPort.findOwnerIdByMerchantId(r.getMerchantId()).orElse(null);
        if (ownerId == null) {
            log.warn("Cannot resolve merchant owner for return {}; skipping automatic restock",
                    r.getReturnId());
            return;
        }
        try {
            inventoryRestockPort.restock(ownerId, r.getReturnWarehouseId(),
                    items.stream()
                            .map(item -> new InventoryRestockPort.Line(item.skuId(), item.qty()))
                            .toList(),
                    "return received: " + r.getReturnId());
        } catch (RuntimeException ex) {
            log.error("Could not restock items for return {}; manual adjustment required",
                    r.getReturnId(), ex);
        }
    }

    private OrderReturn ownedByOwner(String returnId, String merchantId) {
        OrderReturn r = orderReturnPersistencePort.findById(returnId)
                .orElseThrow(() -> new OrderingException(OrderingErrorCode.RETURN_NOT_FOUND));
        if (!r.getMerchantId().equals(merchantId)) {
            throw new OrderingException(OrderingErrorCode.ORDER_NOT_OWNED_BY_MERCHANT);
        }
        return r;
    }
}
