package com.aionn.ordering.application.service;

import com.aionn.ordering.domain.valueobject.ShippingAddress;
import java.time.Clock;
import java.util.Arrays;
import java.time.Instant;
import java.util.Comparator;
import java.util.stream.Collectors;

import com.aionn.ordering.application.dto.order.command.CancelOrderCommand;
import com.aionn.ordering.application.dto.order.command.AdminCancelOrderCommand;
import com.aionn.ordering.application.dto.order.command.ChangeShippingInfoCommand;
import com.aionn.ordering.application.dto.order.command.ChangeShippingAddressCommand;
import com.aionn.ordering.application.dto.order.command.ConfirmDeliveredCommand;
import com.aionn.ordering.application.dto.order.command.ConfirmPreparationCommand;
import com.aionn.ordering.application.dto.order.command.ConfirmShippedCommand;
import com.aionn.ordering.application.dto.order.command.PlaceOrderCommand;
import com.aionn.ordering.application.dto.order.command.PlaceOrderHeadlessCommand;
import com.aionn.ordering.application.dto.order.command.RejectOrderCommand;
import com.aionn.ordering.application.dto.order.result.MerchantOrderAnalyticsResult;
import com.aionn.ordering.application.dto.order.result.PlatformOrderAnalyticsResult;
import com.aionn.ordering.application.dto.order.result.TopProductResult;
import com.aionn.ordering.application.port.out.CartPersistencePort;
import com.aionn.ordering.application.port.out.CompensationTaskPort;
import com.aionn.ordering.application.port.out.CatalogPricingGateway;
import com.aionn.ordering.application.port.out.OrderPersistencePort;
import com.aionn.ordering.application.port.out.OrderPlacementOperationPort;
import com.aionn.ordering.application.port.out.PaymentGateway;
import com.aionn.ordering.application.port.out.ShippingGateway;
import com.aionn.ordering.application.port.out.StockReservationGateway;
import com.aionn.ordering.application.port.out.VoucherGateway;
import com.aionn.ordering.application.port.out.integration.OrderingIntegrationEventPublisherPort;
import com.aionn.ordering.application.policy.OrderDefaultsPolicy;
import com.aionn.ordering.application.policy.OrderingAnalyticsPolicy;
import com.aionn.ordering.application.policy.ReservationPolicy;
import com.aionn.ordering.domain.exception.OrderingErrorCode;
import com.aionn.ordering.domain.exception.OrderingException;
import com.aionn.ordering.domain.model.Cart;
import com.aionn.ordering.domain.model.Order;
import com.aionn.ordering.domain.model.OrderItem;
import com.aionn.ordering.domain.valueobject.OrderStatus;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.sharedkernel.domain.vo.Money;
import com.aionn.contracts.port.catalog.MerchantQueryPort;
import com.aionn.contracts.port.promotion.FlashSaleQueryPort;
import com.aionn.sharedkernel.util.IdGenerator;
import com.aionn.sharedkernel.util.Sha256Hasher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class OrderService {

    private final CartPersistencePort cartPersistencePort;
    private final OrderPersistencePort orderPersistencePort;
    private final EventPublisher eventPublisher;
    private final StockReservationGateway stockReservationGateway;
    private final PaymentGateway paymentGateway;
    private final ShippingGateway shippingGateway;
    private final CatalogPricingGateway catalogPricingGateway;
    private final VoucherGateway voucherGateway;
    private final CartService cartService;
    private final MerchantQueryPort merchantQueryPort;
    private final OrderingIntegrationEventPublisherPort integrationEventPublisher;
    private final ReservationPolicy reservationPolicy;
    private final OrderDefaultsPolicy orderDefaultsPolicy;
    private final OrderingAnalyticsPolicy analyticsPolicy;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;
    private final CompensationTaskPort compensationTaskPort;
    private final OrderPlacementOperationPort placementOperationPort;
    private final FlashSaleQueryPort flashSaleQueryPort;
    private final OrderCancellationOrchestrator cancellationOrchestrator;

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Order placeOrder(PlaceOrderCommand command) {
        validatePaymentSelection(command.gateway(), command.paymentMethodId());
        Cart cart = cartService.loadOwned(command.userId());
        if (cart.isEmpty()) {
            throw new OrderingException(OrderingErrorCode.CART_EMPTY);
        }

        List<PlaceOrderHeadlessCommand.Line> lines = resolveCartLines(cart, command.selectedSkuIds());

        Order result = placeFromLines(
                command.userId(),
                lines,
                command.platformVoucherCode() != null
                        ? command.platformVoucherCode()
                        : cart.getVoucherCode(),
                command.shopVoucherCode(),
                command.shippingVoucherCode(),
                command.shopVoucherCodes(),
                command.notesByMerchant(),
                command.shippingServicesByMerchant(),
                command.paymentMethodId(),
                command.currency(),
                command.shippingAddressSnapshot(), command.idempotencyKey(), command.note(),
                command.shippingService());

        // Remove purchased lines as soon as the order exists. Waiting for the
        // asynchronous payment approval left the cart stale in the UI and let a
        // second checkout submit items that were no longer in the server cart.
        // An idempotent replay of a cancelled/rejected order did not purchase
        // anything, so keep the re-added lines in that case.
        if (result.getStatus() != OrderStatus.CANCELLED
                && result.getStatus() != OrderStatus.REJECTED) {
            transactionTemplate.executeWithoutResult(status ->
                    removePurchasedItemsFromCart(command.userId(), lines));
        }

        return result;
    }

    /**
     * Multi-merchant checkout: one sub-order per merchant under a shared group id,
     * paid by one group payment. Single-merchant selections are accepted as a group
     * of one so callers do not need to branch.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public GroupPlacement placeGroupOrder(PlaceOrderCommand command) {
        validatePaymentSelection(command.gateway(), command.paymentMethodId());
        Cart cart = cartService.loadOwned(command.userId());
        if (cart.isEmpty()) {
            throw new OrderingException(OrderingErrorCode.CART_EMPTY);
        }
        List<PlaceOrderHeadlessCommand.Line> lines = resolveCartLines(cart, command.selectedSkuIds());
        GroupPlacement placement = placeGroupFromLines(
                command.userId(),
                lines,
                command.platformVoucherCode() != null ? command.platformVoucherCode() : cart.getVoucherCode(),
                command.shopVoucherCode(),
                command.shippingVoucherCode(),
                command.shopVoucherCodes(),
                command.notesByMerchant(),
                command.shippingServicesByMerchant(),
                command.paymentMethodId(),
                command.currency(),
                command.shippingAddressSnapshot(), command.idempotencyKey(), command.note(),
                command.shippingService());
        boolean purchased = placement.orders().stream()
                .anyMatch(o -> o.getStatus() != OrderStatus.CANCELLED
                        && o.getStatus() != OrderStatus.REJECTED);
        if (purchased) {
            transactionTemplate.executeWithoutResult(status ->
                    removePurchasedItemsFromCart(command.userId(), lines));
        }
        return placement;
    }

    private List<PlaceOrderHeadlessCommand.Line> resolveCartLines(Cart cart, List<String> selectedSkuIds) {
        List<Map.Entry<String, Integer>> cartLines = cart.snapshot();
        List<PlaceOrderHeadlessCommand.Line> lines;
        boolean hasExplicitSelection = selectedSkuIds != null && !selectedSkuIds.isEmpty();
        if (hasExplicitSelection) {
            Set<String> selected = new HashSet<>(selectedSkuIds);
            lines = cartLines.stream()
                    .filter(e -> selected.contains(e.getKey()))
                    .map(e -> new PlaceOrderHeadlessCommand.Line(e.getKey(), e.getValue()))
                    .toList();
            if (lines.size() != selected.size()) {
                throw new OrderingException(OrderingErrorCode.CART_ITEM_NOT_FOUND,
                        "One or more selected cart items are no longer available in the cart");
            }
        } else {
            lines = cartLines.stream()
                    .map(e -> new PlaceOrderHeadlessCommand.Line(e.getKey(), e.getValue()))
                    .toList();
        }
        if (lines.isEmpty()) {
            throw new OrderingException(OrderingErrorCode.CART_EMPTY);
        }
        return lines;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Order placeOrderHeadless(PlaceOrderHeadlessCommand command) {
        if (command.lines() == null || command.lines().isEmpty()) {
            throw new OrderingException(OrderingErrorCode.CART_EMPTY,
                    "Headless placement requires at least one line");
        }
        return placeFromLines(
                command.userId(),
                command.lines(),
                command.voucherCode(),
                null,
                null,
                null,
                null,
                null,
                command.paymentMethodId(),
                command.currency(),
                command.shippingAddressSnapshot(), command.idempotencyKey(), command.note(),
                command.shippingService());
    }

    private Order placeFromLines(
            String userId,
            List<PlaceOrderHeadlessCommand.Line> lines,
            String platformVoucherCode,
            String shopVoucherCode,
            String shippingVoucherCode,
            Map<String, String> shopVoucherCodes,
            Map<String, String> notesByMerchant,
            Map<String, String> shippingServicesByMerchant,
            String paymentMethodId,
            String requestCurrency,
            ShippingAddress shippingAddress,
            String requestedIdempotencyKey,
            String note,
            String shippingService) {

        if (lines == null || lines.isEmpty() || lines.size() > 100) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "Order must contain between 1 and 100 lines");
        }
        java.util.Set<String> seenSkus = new java.util.HashSet<>();
        for (PlaceOrderHeadlessCommand.Line line : lines) {
            if (line.skuId() == null || line.skuId().isBlank() || line.qty() <= 0) {
                throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                        "Order line requires a non-blank SKU and positive quantity");
            }
            if (!seenSkus.add(line.skuId())) {
                throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                        "Duplicate SKU in order: " + line.skuId());
            }
        }

        List<String> skuIds = lines.stream().map(PlaceOrderHeadlessCommand.Line::skuId).toList();
        Map<String, CatalogPricingGateway.SkuPricing> pricing = catalogPricingGateway.resolve(skuIds);

        for (PlaceOrderHeadlessCommand.Line line : lines) {
            CatalogPricingGateway.SkuPricing skuInfo = pricing.get(line.skuId());
            if (skuInfo == null || !skuInfo.active() || skuInfo.price() == null) {
                throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                        "SKU " + line.skuId() + " is not available for sale");
            }
            if (skuInfo.warehouseId() == null || skuInfo.warehouseId().isBlank()) {
                throw new OrderingException(OrderingErrorCode.ORDER_RESERVATION_FAILED,
                        "No warehouse has available stock for SKU " + line.skuId());
            }
        }

        CatalogPricingGateway.SkuPricing first = pricing.values().iterator().next();
        String merchantId = first.merchantId();
        String effectiveShopVoucherCode = shopVoucherCodes != null
                && shopVoucherCodes.containsKey(merchantId)
                        ? shopVoucherCodes.get(merchantId)
                        : shopVoucherCode;
        String effectiveNote = notesByMerchant != null
                && notesByMerchant.containsKey(merchantId)
                        ? notesByMerchant.get(merchantId)
                        : note;
        String effectiveShippingService = shippingServicesByMerchant != null
                && shippingServicesByMerchant.containsKey(merchantId)
                        ? shippingServicesByMerchant.get(merchantId)
                        : shippingService;
        String pricingCurrency = first.currency();
        for (CatalogPricingGateway.SkuPricing p : pricing.values()) {
            if (!merchantId.equals(p.merchantId())) {
                throw new OrderingException(OrderingErrorCode.ORDER_MULTI_MERCHANT_NOT_SUPPORTED);
            }
            if (!pricingCurrency.equals(p.currency())) {
                throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                        "Cart contains SKUs with mixed currencies");
            }
        }

        if (requestCurrency != null && !requestCurrency.equals(pricingCurrency)) {
            throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                    "Request currency " + requestCurrency
                            + " does not match catalog pricing currency " + pricingCurrency);
        }
        String currency = pricingCurrency;
        String idempotencyKey = (requestedIdempotencyKey == null || requestedIdempotencyKey.isBlank())
                ? "legacy:" + IdGenerator.ulid()
                : requestedIdempotencyKey.trim();
        String requestHash = placementRequestHash(
                userId, lines, platformVoucherCode, shopVoucherCode, shippingVoucherCode,
                shopVoucherCodes, notesByMerchant, shippingServicesByMerchant,
                paymentMethodId, currency, shippingAddress);
        OrderPlacementOperationPort.Operation operation = placementOperationPort.start(
                userId, idempotencyKey, requestHash, IdGenerator.ulid());
        String orderId = operation.orderId();
        if (!operation.completed() && !operation.claimed()) {
            throw new OrderingException(OrderingErrorCode.ORDER_PLACEMENT_IN_PROGRESS,
                    "An order with this idempotency key is already being placed");
        }
        Order replay = orderPersistencePort.findById(orderId).orElse(null);
        if (replay != null) {
            placementOperationPort.complete(userId, idempotencyKey, orderId);
            return replay;
        }

        List<ShippingGateway.Parcel> parcels = toParcels(lines, pricing);
        Money goodsSubtotal = linesSubtotal(lines, pricing, currency);
        Money shippingFee = quoteShippingFee(orderId, merchantId, shippingAddress, currency, parcels,
                goodsSubtotal.amount(), effectiveShippingService);
        Map<String, Integer> flashSaleQuantities = new LinkedHashMap<>();
        for (PlaceOrderHeadlessCommand.Line line : lines) {
            String registrationId = pricing.get(line.skuId()).flashSaleRegistrationId();
            if (registrationId != null) {
                flashSaleQuantities.merge(registrationId, line.qty(), Integer::sum);
            }
        }
        List<FlashSaleQueryPort.Allocation> flashSaleAllocations = flashSaleQuantities.entrySet().stream()
                .map(entry -> new FlashSaleQueryPort.Allocation(entry.getKey(), entry.getValue()))
                .toList();
        try {
            if (!flashSaleAllocations.isEmpty()) {
                flashSaleQueryPort.reserve(orderId, flashSaleAllocations);
            }
        } catch (FlashSaleQueryPort.CapacityExceededException ex) {
            throw new OrderingException(OrderingErrorCode.ORDER_RESERVATION_FAILED,
                    "Flash-sale stock is no longer available");
        }
        List<StockReservationGateway.ReservationLine> reservationLines = lines.stream()
                .map(line -> {
                    CatalogPricingGateway.SkuPricing p = pricing.get(line.skuId());
                    return new StockReservationGateway.ReservationLine(
                            line.skuId(), p.warehouseId(), line.qty(),
                            p.price(), currency);
                }).toList();
        List<StockReservationGateway.Reservation> reservations;
        int ttlSeconds = reservationPolicy.ttlSeconds();
        try {
            reservations = stockReservationGateway.reserveAll(orderId, reservationLines, ttlSeconds);
        } catch (StockReservationGateway.ReservationException ex) {
            releaseFlashSaleBestEffort(orderId);
            throw new OrderingException(OrderingErrorCode.ORDER_RESERVATION_FAILED,
                    "Reservation failed for SKU " + ex.getSkuId() + ": " + ex.getMessage());
        } catch (RuntimeException ex) {
            releaseFlashSaleBestEffort(orderId);
            throw ex;
        }

        List<OrderItem> items = new ArrayList<>(reservations.size());
        Money lineSubtotal = Money.zero(currency);
        for (StockReservationGateway.Reservation r : reservations) {
            Money unit = Money.of(r.unitPrice(), currency);
            CatalogPricingGateway.SkuPricing sku = pricing.get(r.skuId());
            Money originalUnit = sku == null || sku.originalPrice() == null
                    ? null
                    : Money.of(sku.originalPrice(), currency);
            items.add(new OrderItem(r.skuId(), r.qty(), unit, r.warehouseId(), r.reservationId(),
                    sku == null ? null : sku.productName(),
                    sku == null ? null : sku.imageUrl(),
                    sku == null ? null : sku.variantLabel(),
                    originalUnit));
            lineSubtotal = lineSubtotal.add(unit.multiply(r.qty()));
        }

        Money subtotal = lineSubtotal;
        Order placed;
        try {
            // Voucher consumption and order persistence commit atomically; a failed save rolls it back.
            placed = transactionTemplate.execute(status -> {
                Money discountedSubtotal = subtotal;
                Money discountedShipping = shippingFee;
                List<String> orderCategoryIds = pricing.values().stream()
                        .flatMap(sku -> sku.categoryIds().stream())
                        .distinct()
                        .toList();
                Set<String> appliedCodes = new HashSet<>();
                boolean shippingVoucherApplied = false;
                for (String rawCode : new String[] {
                        platformVoucherCode, effectiveShopVoucherCode, shippingVoucherCode }) {
                    if (rawCode == null || rawCode.isBlank()) {
                        continue;
                    }
                    String code = rawCode.trim();
                    if (!appliedCodes.add(code)) {
                        throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                                "Duplicate voucher code: " + code);
                    }
                    boolean isShippingSlot = code.equals(
                            shippingVoucherCode == null ? null : shippingVoucherCode.trim());
                    BigDecimal conditionBase = isShippingSlot
                            ? subtotal.amount()
                            : discountedSubtotal.amount();
                    VoucherGateway.Discount discount = voucherGateway.apply(
                            userId, merchantId, code, orderId, conditionBase, currency,
                            orderCategoryIds);
                    if (!discount.valid()) {
                        throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                                "Voucher invalid: " + discount.reason());
                    }
                    validateVoucherDiscount(discount, currency);
                    if (discount.freeShipping()) {
                        if (shippingVoucherApplied) {
                            throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                                    "Only one shipping voucher can be applied per order");
                        }
                        shippingVoucherApplied = true;
                        BigDecimal waived = discount.amount().min(discountedShipping.amount());
                        discountedShipping = Money.of(
                                discountedShipping.amount().subtract(waived).max(BigDecimal.ZERO),
                                currency);
                    } else {
                        if (isShippingSlot) {
                            throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                                    "Shipping slot only accepts a free-shipping voucher");
                        }
                        BigDecimal newSubtotal = discountedSubtotal.amount()
                                .subtract(discount.amount()).max(BigDecimal.ZERO);
                        discountedSubtotal = Money.of(newSubtotal, currency);
                    }
                }

                String proposalId = "prop-" + IdGenerator.ulid();
                Order order = Order.place(orderId, userId, merchantId, proposalId,
                        paymentMethodId, currency, items, shippingAddress, discountedShipping, discountedSubtotal,
                        clock.instant());
                order.attachNote(effectiveNote);
                order.attachShippingService(effectiveShippingService);
                Order saved = orderPersistencePort.save(order);
                eventPublisher.publish(order.pullEvents());
                integrationEventPublisher.publishOrderPlaced(saved);
                if (paymentMethodId == null || "COD".equalsIgnoreCase(paymentMethodId)) {
                    saved.approve(null, clock.instant());
                    saved = orderPersistencePort.save(saved);
                    eventPublisher.publish(saved.pullEvents());
                    integrationEventPublisher.publishOrderApproved(saved.getOrderId(), null);
                }
                return saved;
            });
        } catch (RuntimeException failure) {
            compensateFailedPlacement(orderId, reservations);
            throw failure;
        }
        // Order committed: a failure to record completion must not release its stock/voucher.
        placementOperationPort.complete(userId, idempotencyKey, orderId);
        return placed;
    }

    private GroupPlacement placeGroupFromLines(
            String userId,
            List<PlaceOrderHeadlessCommand.Line> lines,
            String platformVoucherCode,
            String shopVoucherCode,
            String shippingVoucherCode,
            Map<String, String> shopVoucherCodes,
            Map<String, String> notesByMerchant,
            Map<String, String> shippingServicesByMerchant,
            String paymentMethodId,
            String requestCurrency,
            ShippingAddress shippingAddress,
            String requestedIdempotencyKey,
            String note,
            String shippingService) {

        validateLines(lines);
        Map<String, CatalogPricingGateway.SkuPricing> pricing = resolvePricing(lines);
        String currency = resolveCurrency(pricing, requestCurrency);

        String idempotencyKey = (requestedIdempotencyKey == null || requestedIdempotencyKey.isBlank())
                ? "legacy:" + IdGenerator.ulid()
                : requestedIdempotencyKey.trim();
        String requestHash = placementRequestHash(
                userId, lines, platformVoucherCode, shopVoucherCode, shippingVoucherCode,
                shopVoucherCodes, notesByMerchant, shippingServicesByMerchant,
                paymentMethodId, currency, shippingAddress);
        OrderPlacementOperationPort.Operation operation = placementOperationPort.start(
                userId, idempotencyKey, requestHash, IdGenerator.ulid());
        String groupId = operation.orderId();
        if (!operation.completed() && !operation.claimed()) {
            throw new OrderingException(OrderingErrorCode.ORDER_PLACEMENT_IN_PROGRESS,
                    "An order with this idempotency key is already being placed");
        }
        List<Order> replay = orderPersistencePort.findByParentOrderId(groupId);
        if (!replay.isEmpty()) {
            placementOperationPort.complete(userId, idempotencyKey, groupId);
            return new GroupPlacement(groupId, replay);
        }

        Map<String, List<PlaceOrderHeadlessCommand.Line>> byMerchant = new LinkedHashMap<>();
        for (PlaceOrderHeadlessCommand.Line line : lines) {
            byMerchant.computeIfAbsent(pricing.get(line.skuId()).merchantId(), key -> new ArrayList<>())
                    .add(line);
        }

        List<GroupDraft> drafts = new ArrayList<>(byMerchant.size());
        int position = 0;
        for (Map.Entry<String, List<PlaceOrderHeadlessCommand.Line>> entry : byMerchant.entrySet()) {
            position++;
            String subOrderId = groupId + "-" + position;
            List<ShippingGateway.Parcel> parcels = toParcels(entry.getValue(), pricing);
            Money goodsSubtotal = linesSubtotal(entry.getValue(), pricing, currency);
            Money shippingFee = quoteShippingFee(subOrderId, entry.getKey(), shippingAddress, currency,
                    parcels, goodsSubtotal.amount(),
                    mapValue(shippingServicesByMerchant, entry.getKey(), shippingService));
            drafts.add(new GroupDraft(entry.getKey(), subOrderId, entry.getValue(), goodsSubtotal,
                    shippingFee, flashSaleAllocations(entry.getValue(), pricing)));
        }

        List<StockReservationGateway.Reservation> allReservations = new ArrayList<>();
        List<String> flashSaleOrderIds = new ArrayList<>();
        try {
            reserveGroupStock(drafts, pricing, currency, allReservations, flashSaleOrderIds);
        } catch (RuntimeException failure) {
            releaseGroupReservations(allReservations, flashSaleOrderIds);
            throw failure;
        }

        GroupPlacement placed;
        try {
            placed = transactionTemplate.execute(status -> {
                List<BigDecimal> goodsBases = drafts.stream()
                        .map(draft -> draft.goodsSubtotal.amount())
                        .toList();
                List<BigDecimal> shippingBases = drafts.stream()
                        .map(draft -> draft.shippingFee.amount())
                        .toList();
                BigDecimal totalGoods = goodsBases.stream()
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                List<String> groupCategories = pricing.values().stream()
                        .flatMap(sku -> sku.categoryIds().stream())
                        .distinct()
                        .toList();

                Set<String> appliedCodes = new HashSet<>();
                BigDecimal platformDiscount = BigDecimal.ZERO;
                Map<Integer, BigDecimal> shopDiscounts = new java.util.HashMap<>();
                BigDecimal shippingDiscount = BigDecimal.ZERO;
                boolean shippingVoucherApplied = false;

                if (platformVoucherCode != null && !platformVoucherCode.isBlank()) {
                    String code = requireUniqueVoucher(platformVoucherCode, appliedCodes);
                    VoucherGateway.Discount discount = voucherGateway.apply(
                            userId, null, code, groupId, totalGoods, currency, groupCategories);
                    validateVoucherDiscount(discount, currency);
                    if (discount.freeShipping()) {
                        shippingVoucherApplied = true;
                        shippingDiscount = shippingDiscount.add(discount.amount());
                    } else {
                        platformDiscount = discount.amount().min(totalGoods);
                    }
                }

                java.util.Set<String> shopCodes = new java.util.LinkedHashSet<>();
                java.util.Set<String> orderMerchants = drafts.stream()
                        .map(draft -> draft.merchantId)
                        .collect(java.util.stream.Collectors.toSet());
                if (shopVoucherCodes != null) {
                    // Ignore stale selections for shops that are no longer in this order.
                    shopVoucherCodes.forEach((merchantId, code) -> {
                        if (merchantId == null || merchantId.isBlank()
                                || orderMerchants.contains(merchantId)) {
                            shopCodes.add(code);
                        }
                    });
                }
                if (shopVoucherCode != null) {
                    shopCodes.add(shopVoucherCode);
                }
                for (String rawShopCode : shopCodes) {
                    if (rawShopCode == null || rawShopCode.isBlank()) {
                        continue;
                    }
                    String code = requireUniqueVoucher(rawShopCode, appliedCodes);
                    boolean matched = false;
                    for (int i = 0; i < drafts.size(); i++) {
                        GroupDraft draft = drafts.get(i);
                        VoucherGateway.Discount discount = voucherGateway.apply(
                                userId, draft.merchantId, code, groupId, draft.goodsSubtotal.amount(),
                                currency, voucherCategories(draft.lines, pricing));
                        if (!discount.valid()) {
                            if ("voucher-wrong-shop".equals(discount.reason())) {
                                continue;
                            }
                            throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                                    "Voucher invalid: " + discount.reason());
                        }
                        validateVoucherDiscount(discount, currency);
                        if (discount.freeShipping()) {
                            throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                                    "Shop vouchers cannot be free shipping");
                        }
                        shopDiscounts.merge(i,
                                discount.amount().min(draft.goodsSubtotal.amount()), BigDecimal::add);
                        matched = true;
                        break;
                    }
                    if (!matched) {
                        throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                                "Shop voucher does not belong to any merchant in this order");
                    }
                }

                if (shippingVoucherCode != null && !shippingVoucherCode.isBlank()) {
                    String code = requireUniqueVoucher(shippingVoucherCode, appliedCodes);
                    VoucherGateway.Discount discount = voucherGateway.apply(
                            userId, null, code, groupId, totalGoods, currency, groupCategories);
                    if (!discount.valid() && "voucher-wrong-shop".equals(discount.reason())) {
                        for (GroupDraft draft : drafts) {
                            discount = voucherGateway.apply(userId, draft.merchantId, code, groupId,
                                    totalGoods, currency, groupCategories);
                            if (discount.valid() || !"voucher-wrong-shop".equals(discount.reason())) {
                                break;
                            }
                        }
                    }
                    if (!discount.valid()) {
                        throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                                "Voucher invalid: " + discount.reason());
                    }
                    validateVoucherDiscount(discount, currency);
                    if (!discount.freeShipping()) {
                        throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                                "Shipping slot only accepts a free-shipping voucher");
                    }
                    if (shippingVoucherApplied) {
                        throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                                "Only one shipping voucher can be applied per order");
                    }
                    shippingVoucherApplied = true;
                    shippingDiscount = shippingDiscount.add(discount.amount());
                }

                BigDecimal totalShipping = shippingBases.stream()
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                List<BigDecimal> platformShares = allocateProportionally(platformDiscount, goodsBases);
                List<BigDecimal> shippingShares = allocateProportionally(
                        shippingDiscount.min(totalShipping), shippingBases);

                List<Order> orders = new ArrayList<>(drafts.size());
                for (int i = 0; i < drafts.size(); i++) {
                    GroupDraft draft = drafts.get(i);
                    BigDecimal shopShare = shopDiscounts.getOrDefault(i, BigDecimal.ZERO);
                    BigDecimal merchandise = draft.goodsSubtotal.amount()
                            .subtract(platformShares.get(i))
                            .subtract(shopShare)
                            .max(BigDecimal.ZERO);
                    BigDecimal shipping = draft.shippingFee.amount()
                            .subtract(shippingShares.get(i))
                            .max(BigDecimal.ZERO);
                    Order order = Order.placeInGroup(groupId, draft.subOrderId, userId, draft.merchantId,
                            "prop-" + IdGenerator.ulid(), paymentMethodId, currency, draft.items,
                            shippingAddress, Money.of(shipping, currency), Money.of(merchandise, currency),
                            clock.instant());
                    order.attachNote(mapValue(notesByMerchant, draft.merchantId, note));
                    order.attachShippingService(
                            mapValue(shippingServicesByMerchant, draft.merchantId, shippingService));
                    Order saved = orderPersistencePort.save(order);
                    eventPublisher.publish(order.pullEvents());
                    integrationEventPublisher.publishOrderPlaced(saved);
                    if (paymentMethodId == null || "COD".equalsIgnoreCase(paymentMethodId)) {
                        saved.approve(null, clock.instant());
                        saved = orderPersistencePort.save(saved);
                        eventPublisher.publish(saved.pullEvents());
                        integrationEventPublisher.publishOrderApproved(saved.getOrderId(), null);
                    }
                    orders.add(saved);
                }
                return new GroupPlacement(groupId, orders);
            });
        } catch (RuntimeException failure) {
            releaseGroupReservations(allReservations, flashSaleOrderIds);
            throw failure;
        }

        // Orders committed: a failure to record completion must not release stock.
        placementOperationPort.complete(userId, idempotencyKey, groupId);
        return placed;
    }

    private void validateLines(List<PlaceOrderHeadlessCommand.Line> lines) {
        if (lines == null || lines.isEmpty() || lines.size() > 100) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "Order must contain between 1 and 100 lines");
        }
        Set<String> seenSkus = new HashSet<>();
        for (PlaceOrderHeadlessCommand.Line line : lines) {
            if (line.skuId() == null || line.skuId().isBlank() || line.qty() <= 0) {
                throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                        "Order line requires a non-blank SKU and positive quantity");
            }
            if (!seenSkus.add(line.skuId())) {
                throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                        "Duplicate SKU in order: " + line.skuId());
            }
        }
    }

    private Map<String, CatalogPricingGateway.SkuPricing> resolvePricing(
            List<PlaceOrderHeadlessCommand.Line> lines) {
        List<String> skuIds = lines.stream().map(PlaceOrderHeadlessCommand.Line::skuId).toList();
        Map<String, CatalogPricingGateway.SkuPricing> pricing = catalogPricingGateway.resolve(skuIds);
        for (PlaceOrderHeadlessCommand.Line line : lines) {
            CatalogPricingGateway.SkuPricing skuInfo = pricing.get(line.skuId());
            if (skuInfo == null || !skuInfo.active() || skuInfo.price() == null) {
                throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                        "SKU " + line.skuId() + " is not available for sale");
            }
            if (skuInfo.warehouseId() == null || skuInfo.warehouseId().isBlank()) {
                throw new OrderingException(OrderingErrorCode.ORDER_RESERVATION_FAILED,
                        "No warehouse has available stock for SKU " + line.skuId());
            }
        }
        return pricing;
    }

    private String resolveCurrency(Map<String, CatalogPricingGateway.SkuPricing> pricing,
            String requestCurrency) {
        String currency = null;
        for (CatalogPricingGateway.SkuPricing p : pricing.values()) {
            if (currency == null) {
                currency = p.currency();
            } else if (!currency.equals(p.currency())) {
                throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                        "Cart contains SKUs with mixed currencies");
            }
        }
        if (requestCurrency != null && !requestCurrency.equals(currency)) {
            throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                    "Request currency " + requestCurrency
                            + " does not match catalog pricing currency " + currency);
        }
        return currency;
    }

    private List<FlashSaleQueryPort.Allocation> flashSaleAllocations(
            List<PlaceOrderHeadlessCommand.Line> lines,
            Map<String, CatalogPricingGateway.SkuPricing> pricing) {
        Map<String, Integer> quantities = new LinkedHashMap<>();
        for (PlaceOrderHeadlessCommand.Line line : lines) {
            String registrationId = pricing.get(line.skuId()).flashSaleRegistrationId();
            if (registrationId != null) {
                quantities.merge(registrationId, line.qty(), Integer::sum);
            }
        }
        return quantities.entrySet().stream()
                .map(entry -> new FlashSaleQueryPort.Allocation(entry.getKey(), entry.getValue()))
                .toList();
    }

    private void reserveGroupStock(
            List<GroupDraft> drafts,
            Map<String, CatalogPricingGateway.SkuPricing> pricing,
            String currency,
            List<StockReservationGateway.Reservation> allReservations,
            List<String> flashSaleOrderIds) {
        int ttlSeconds = reservationPolicy.ttlSeconds();
        for (GroupDraft draft : drafts) {
            if (!draft.flashSaleAllocations.isEmpty()) {
                try {
                    flashSaleQueryPort.reserve(draft.subOrderId, draft.flashSaleAllocations);
                    flashSaleOrderIds.add(draft.subOrderId);
                } catch (FlashSaleQueryPort.CapacityExceededException ex) {
                    throw new OrderingException(OrderingErrorCode.ORDER_RESERVATION_FAILED,
                            "Flash-sale stock is no longer available");
                }
            }
            List<StockReservationGateway.ReservationLine> reservationLines = draft.lines.stream()
                    .map(line -> {
                        CatalogPricingGateway.SkuPricing p = pricing.get(line.skuId());
                        return new StockReservationGateway.ReservationLine(
                                line.skuId(), p.warehouseId(), line.qty(), p.price(), currency);
                    }).toList();
            List<StockReservationGateway.Reservation> reservations;
            try {
                reservations = stockReservationGateway.reserveAll(
                        draft.subOrderId, reservationLines, ttlSeconds);
            } catch (StockReservationGateway.ReservationException ex) {
                throw new OrderingException(OrderingErrorCode.ORDER_RESERVATION_FAILED,
                        "Reservation failed for SKU " + ex.getSkuId() + ": " + ex.getMessage());
            }
            allReservations.addAll(reservations);
            draft.items.addAll(toOrderItems(reservations, pricing, currency));
        }
    }

    private List<OrderItem> toOrderItems(List<StockReservationGateway.Reservation> reservations,
            Map<String, CatalogPricingGateway.SkuPricing> pricing, String currency) {
        List<OrderItem> items = new ArrayList<>(reservations.size());
        for (StockReservationGateway.Reservation r : reservations) {
            Money unit = Money.of(r.unitPrice(), currency);
            CatalogPricingGateway.SkuPricing sku = pricing.get(r.skuId());
            Money originalUnit = sku == null || sku.originalPrice() == null
                    ? null
                    : Money.of(sku.originalPrice(), currency);
            items.add(new OrderItem(r.skuId(), r.qty(), unit, r.warehouseId(), r.reservationId(),
                    sku == null ? null : sku.productName(),
                    sku == null ? null : sku.imageUrl(),
                    sku == null ? null : sku.variantLabel(),
                    originalUnit));
        }
        return items;
    }

    private void releaseGroupReservations(List<StockReservationGateway.Reservation> reservations,
            List<String> flashSaleOrderIds) {
        for (String orderId : flashSaleOrderIds) {
            releaseFlashSaleBestEffort(orderId);
        }
        releaseReservations(reservations, "order-placement-failed");
    }

    private static String requireUniqueVoucher(String rawCode, Set<String> appliedCodes) {
        String code = rawCode.trim();
        if (!appliedCodes.add(code)) {
            throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                    "Duplicate voucher code: " + code);
        }
        return code;
    }

    private static List<String> voucherCategories(List<PlaceOrderHeadlessCommand.Line> lines,
            Map<String, CatalogPricingGateway.SkuPricing> pricing) {
        return lines.stream()
                .map(line -> pricing.get(line.skuId()))
                .filter(java.util.Objects::nonNull)
                .flatMap(sku -> sku.categoryIds().stream())
                .distinct()
                .toList();
    }

    /**
     * Splits {@code total} across {@code bases} proportionally. Earlier entries are
     * rounded down to cents and the last entry absorbs the rounding remainder (and,
     * defensively, any overflow when the last base is too small).
     */
    private static List<BigDecimal> allocateProportionally(BigDecimal total, List<BigDecimal> bases) {
        List<BigDecimal> shares = new ArrayList<>(bases.size());
        BigDecimal sumBases = bases.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (bases.isEmpty()) {
            return shares;
        }
        BigDecimal amount = total == null ? BigDecimal.ZERO : total.max(BigDecimal.ZERO).min(sumBases);
        if (sumBases.signum() == 0) {
            for (int i = 0; i < bases.size(); i++) {
                shares.add(BigDecimal.ZERO);
            }
            return shares;
        }
        BigDecimal allocated = BigDecimal.ZERO;
        for (int i = 0; i < bases.size() - 1; i++) {
            BigDecimal share = amount.multiply(bases.get(i))
                    .divide(sumBases, 2, java.math.RoundingMode.DOWN)
                    .min(bases.get(i));
            shares.add(share);
            allocated = allocated.add(share);
        }
        int last = bases.size() - 1;
        BigDecimal lastShare = amount.subtract(allocated);
        BigDecimal lastBase = bases.get(last);
        if (lastShare.compareTo(lastBase) > 0) {
            BigDecimal overflow = lastShare.subtract(lastBase);
            lastShare = lastBase;
            for (int i = last - 1; i >= 0 && overflow.signum() > 0; i--) {
                BigDecimal room = bases.get(i).subtract(shares.get(i));
                if (room.signum() <= 0) {
                    continue;
                }
                BigDecimal extra = room.min(overflow);
                shares.set(i, shares.get(i).add(extra));
                overflow = overflow.subtract(extra);
            }
        }
        shares.add(lastShare.max(BigDecimal.ZERO));
        return shares;
    }

    private static final class GroupDraft {
        private final String merchantId;
        private final String subOrderId;
        private final List<PlaceOrderHeadlessCommand.Line> lines;
        private final Money goodsSubtotal;
        private final Money shippingFee;
        private final List<FlashSaleQueryPort.Allocation> flashSaleAllocations;
        private final List<OrderItem> items = new ArrayList<>();

        private GroupDraft(String merchantId, String subOrderId,
                List<PlaceOrderHeadlessCommand.Line> lines, Money goodsSubtotal, Money shippingFee,
                List<FlashSaleQueryPort.Allocation> flashSaleAllocations) {
            this.merchantId = merchantId;
            this.subOrderId = subOrderId;
            this.lines = lines;
            this.goodsSubtotal = goodsSubtotal;
            this.shippingFee = shippingFee;
            this.flashSaleAllocations = flashSaleAllocations;
        }
    }

    public record GroupPlacement(String groupId, List<Order> orders) {
    }

    private record CarrierReturnOutcome(Order order, String taskId, String paymentId,
            BigDecimal refundAmount, String currency, String reason,
            List<CompensationTaskPort.Task> cancellationTasks) {
    }

    public Order approvePayment(String orderId, String paymentId) {
        return approvePayment(orderId, paymentId, null, null);
    }

    public Order approvePayment(String orderId, String paymentId, BigDecimal capturedAmount, String capturedCurrency) {
        // Pessimistic row lock so a concurrent cancelOnPaymentFailure can't race this approve.
        ApprovalOutcome outcome = transactionTemplate.execute(status -> {
            Order order = orderPersistencePort.findByIdForUpdate(orderId).orElse(null);
            if (order != null) {
                return approveSingleOrder(order, paymentId, capturedAmount, capturedCurrency);
            }
            List<Order> groupOrders = orderPersistencePort.findByParentOrderIdForUpdate(orderId);
            if (groupOrders == null || groupOrders.isEmpty()) {
                throw new OrderingException(OrderingErrorCode.ORDER_NOT_FOUND);
            }
            return approveGroupOrders(orderId, groupOrders, paymentId, capturedAmount, capturedCurrency);
        });
        for (Order order : outcome.orders()) {
            List<PlaceOrderHeadlessCommand.Line> lines = order.getItems().stream()
                    .map(item -> new PlaceOrderHeadlessCommand.Line(item.skuId(), item.qty()))
                    .toList();
            removePurchasedItemsFromCart(order.getUserId(), lines);
        }
        if (outcome.refund() != null) {
            refund(outcome.refund());
        }
        return outcome.primary();
    }

    private ApprovalOutcome approveSingleOrder(Order order, String paymentId,
            BigDecimal capturedAmount, String capturedCurrency) {
        if (order.getStatus() == OrderStatus.APPROVED) {
            if (java.util.Objects.equals(order.getPaymentId(), paymentId)) {
                return new ApprovalOutcome(order, List.of(order), null);
            }
            RefundRequest refund = new RefundRequest(order.getOrderId(), order.getUserId(),
                    paymentId,
                    capturedAmount != null ? capturedAmount : order.getTotalAmount().amount(),
                    capturedCurrency != null ? capturedCurrency : order.getCurrency(),
                    "duplicate payment capture",
                    "order:" + order.getOrderId() + ":refund:" + paymentId,
                    "refund:" + order.getOrderId() + ":" + paymentId);
            return new ApprovalOutcome(order, List.of(order), refund);
        }
        if (order.getStatus() == OrderStatus.CANCELLED || order.getStatus() == OrderStatus.REJECTED) {
            RefundRequest refund = new RefundRequest(order.getOrderId(), order.getUserId(),
                    paymentId,
                    capturedAmount != null ? capturedAmount : order.getTotalAmount().amount(),
                    capturedCurrency != null ? capturedCurrency : order.getCurrency(),
                    "payment captured after cancellation",
                    "order:" + order.getOrderId() + ":refund:" + paymentId,
                    "refund:" + order.getOrderId() + ":" + paymentId);
            return new ApprovalOutcome(order, List.of(order), refund);
        }
        order.approve(paymentId, clock.instant());
        Order persisted = orderPersistencePort.save(order);
        eventPublisher.publish(persisted.pullEvents());
        integrationEventPublisher.publishOrderApproved(persisted.getOrderId(), paymentId);
        return new ApprovalOutcome(persisted, List.of(persisted), null);
    }

    private ApprovalOutcome approveGroupOrders(String groupId, List<Order> orders, String paymentId,
            BigDecimal capturedAmount, String capturedCurrency) {
        boolean duplicateCapture = false;
        BigDecimal cancelledTotal = BigDecimal.ZERO;
        String currency = capturedCurrency != null ? capturedCurrency : orders.get(0).getCurrency();
        for (Order order : orders) {
            if (order.getStatus() == OrderStatus.APPROVED) {
                if (!java.util.Objects.equals(order.getPaymentId(), paymentId)) {
                    duplicateCapture = true;
                }
                continue;
            }
            if (order.getStatus() == OrderStatus.CANCELLED || order.getStatus() == OrderStatus.REJECTED) {
                cancelledTotal = cancelledTotal.add(order.getTotalAmount().amount());
                continue;
            }
            order.approve(paymentId, clock.instant());
            Order persisted = orderPersistencePort.save(order);
            eventPublisher.publish(persisted.pullEvents());
            integrationEventPublisher.publishOrderApproved(persisted.getOrderId(), paymentId);
        }

        RefundRequest refund = null;
        if (duplicateCapture) {
            BigDecimal amount = capturedAmount != null ? capturedAmount
                    : orders.stream().map(o -> o.getTotalAmount().amount())
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
            refund = new RefundRequest(groupId, orders.get(0).getUserId(), paymentId, amount, currency,
                    "duplicate payment capture",
                    "group:" + groupId + ":refund:" + paymentId,
                    "refund:group:" + groupId + ":" + paymentId);
        } else if (cancelledTotal.signum() > 0) {
            refund = new RefundRequest(groupId, orders.get(0).getUserId(), paymentId, cancelledTotal, currency,
                    "payment captured after cancellation",
                    "group:" + groupId + ":refund:" + paymentId,
                    "refund:group:" + groupId + ":" + paymentId);
        }
        return new ApprovalOutcome(orders.get(0), orders, refund);
    }

    private void refund(RefundRequest request) {
        compensationTaskPort.enqueue(new CompensationTaskPort.Task(
                request.taskId(), CompensationTaskPort.Type.REFUND, request.paymentId(),
                request.userId(), request.orderId(), request.reason(), 0,
                request.amount(), request.currency()));
        try {
            paymentGateway.refund(request.paymentId(), request.amount(), request.currency(),
                    request.reason(), request.idempotencyKey());
            completeCompensation(request.taskId());
        } catch (RuntimeException ex) {
            log.warn("Refund for payment group/order {} failed; retry task {} remains pending",
                    request.orderId(), request.taskId(), ex);
        }
    }

    private record ApprovalOutcome(Order primary, List<Order> orders, RefundRequest refund) {
    }

    private record RefundRequest(String orderId, String userId, String paymentId, BigDecimal amount,
            String currency, String reason, String idempotencyKey, String taskId) {
    }

    private void removePurchasedItemsFromCart(String userId, List<PlaceOrderHeadlessCommand.Line> lines) {
        Cart freshCart = cartService.loadOwned(userId);
        for (PlaceOrderHeadlessCommand.Line line : lines) {
            freshCart.removeItemIfPresent(line.skuId(), clock.instant());
        }
        if (freshCart.isEmpty()) {
            freshCart.clear("order-placed", clock.instant());
        } else if (freshCart.getVoucherCode() != null) {
            freshCart.removeVoucher(clock.instant());
        }
        cartPersistencePort.save(freshCart);
        eventPublisher.publish(freshCart.pullEvents());
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Order confirmPreparation(ConfirmPreparationCommand command) {
        Order saved = transactionTemplate.execute(status -> {
            String merchantId = requireMerchantIdForOwner(command.ownerId());
            Order order = ownedByMerchant(command.orderId(), merchantId);
            order.confirmPreparation(clock.instant());
            Order persisted = orderPersistencePort.save(order);
            eventPublisher.publish(order.pullEvents());
            return persisted;
        });
        triggerShipmentRegistration(saved);
        return saved;
    }

    private void triggerShipmentRegistration(Order order) {
        String taskId = shipmentRegistrationTaskId(order.getOrderId());
        enqueueCompensation(new CompensationTaskPort.Task(
                taskId, CompensationTaskPort.Type.SHIPMENT_REGISTER, order.getOrderId(),
                order.getUserId(), order.getOrderId(), "auto-register", 0));
        try {
            createAndRegisterShipment(order);
            completeCompensation(taskId);
        } catch (RuntimeException ex) {
            log.warn("Auto-shipment registration failed for order {}; retry task {} remains pending",
                    order.getOrderId(), taskId, ex);
        }
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void retryShipmentRegistration(String orderId) {
        Order order = required(orderId);
        if (order.getStatus() != OrderStatus.PREPARING) {
            return;
        }
        createAndRegisterShipment(order);
    }

    public void enqueueShipmentRegistration(String orderId) {
        enqueueCompensation(new CompensationTaskPort.Task(
                shipmentRegistrationTaskId(orderId), CompensationTaskPort.Type.SHIPMENT_REGISTER, orderId,
                null, orderId, "shipment-registration-reconcile", 0));
    }

    private void createAndRegisterShipment(Order order) {
        BigDecimal fee = order.getShippingFee() == null ? null : order.getShippingFee().amount();
        shippingGateway.createAndRegister(order.getOrderId(), order.getMerchantId(),
                order.getUserId(), order.getShippingAddress(), null, fee, order.getCurrency(),
                toParcels(order));
    }

    private static String shipmentRegistrationTaskId(String orderId) {
        return "shipment-register:" + orderId;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Order cancel(CancelOrderCommand command) {
        if (shippingGateway.hasPickedUpShipment(command.orderId())) {
            throw new OrderingException(OrderingErrorCode.ORDER_ALREADY_PICKED_UP);
        }
        CancellationResult result = transactionTemplate.execute(status -> {
            Order order = ownedByUser(command.orderId(), command.userId());
            if (order.getStatus().isPickedUpByCarrier()) {
                throw new OrderingException(OrderingErrorCode.ORDER_ALREADY_PICKED_UP);
            }
            order.cancel("USER_CANCELLED", command.reason(), clock.instant());
            Order persisted = orderPersistencePort.save(order);
            eventPublisher.publish(order.pullEvents());
            integrationEventPublisher.publishOrderCancelled(persisted.getOrderId(), "USER_CANCELLED",
                    command.reason(), OrderingIntegrationEventPublisherPort.CancellationKind.USER_CANCELLED);
            enqueueRefundTaskIfPaid(persisted, persisted.getPaymentId(), null, null, "user cancellation");
            List<CompensationTaskPort.Task> tasks = cancellationOrchestrator.scheduleCancellation(
                    persisted, "USER_CANCELLED", command.reason(), "order-cancelled", true);
            return new CancellationResult(persisted, tasks);
        });
        cancellationOrchestrator.executeScheduledCancellation(result.cancellationTasks());
        Order saved = result.order();
        refundIfPaid(saved, saved.getPaymentId(), null, null, "user cancellation");
        return saved;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Order adminCancel(AdminCancelOrderCommand command) {
        if (shippingGateway.hasPickedUpShipment(command.orderId())) {
            throw new OrderingException(OrderingErrorCode.ORDER_ALREADY_PICKED_UP);
        }
        CancellationResult result = transactionTemplate.execute(status -> {
            Order order = orderPersistencePort.findByIdForUpdate(command.orderId())
                    .orElseThrow(() -> new OrderingException(OrderingErrorCode.ORDER_NOT_FOUND));
            if (order.getStatus().isPickedUpByCarrier()) {
                throw new OrderingException(OrderingErrorCode.ORDER_ALREADY_PICKED_UP);
            }
            order.cancel("ADMIN_OVERRIDE", command.reason(), clock.instant());
            Order persisted = orderPersistencePort.save(order);
            eventPublisher.publish(order.pullEvents());
            integrationEventPublisher.publishOrderCancelled(
                    persisted.getOrderId(), "ADMIN_OVERRIDE", command.reason(),
                    OrderingIntegrationEventPublisherPort.CancellationKind.ADMIN_CANCELLED);
            log.info("Admin {} cancelled order {}: {}", command.adminId(),
                    persisted.getOrderId(), command.reason());
            enqueueRefundTaskIfPaid(persisted, persisted.getPaymentId(), null, null, "admin cancellation");
            List<CompensationTaskPort.Task> tasks = cancellationOrchestrator.scheduleCancellation(
                    persisted, "ADMIN_OVERRIDE", command.reason(), "admin-cancelled", true);
            return new CancellationResult(persisted, tasks);
        });
        cancellationOrchestrator.executeScheduledCancellation(result.cancellationTasks());
        Order saved = result.order();
        refundIfPaid(saved, saved.getPaymentId(), null, null, "admin cancellation");
        return saved;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Order cancelOnPaymentFailure(String orderId, String errorCode, String reason) {
        String failureReason = reason == null || reason.isBlank() ? errorCode : reason;
        PaymentFailureCancellation outcome = transactionTemplate.execute(status -> {
            List<CompensationTaskPort.Task> tasks = new ArrayList<>();
            Order order = orderPersistencePort.findByIdForUpdate(orderId).orElse(null);
            if (order == null) {
                List<Order> group = orderPersistencePort.findByParentOrderIdForUpdate(orderId);
                if (group == null || group.isEmpty()) {
                    throw new OrderingException(OrderingErrorCode.ORDER_NOT_FOUND);
                }
                List<Order> all = new ArrayList<>(group.size());
                for (Order child : group) {
                    if (child.getStatus() == OrderStatus.PENDING) {
                        Order cancelled = cancelSingleOnPaymentFailure(child, errorCode, reason);
                        all.add(cancelled);
                        tasks.addAll(schedulePaymentFailureCancellation(cancelled, failureReason, null));
                    } else {
                        all.add(cancelSingleOnPaymentFailure(child, errorCode, reason));
                    }
                }
                boolean wholeGroupCancelled = all.stream()
                        .allMatch(o -> o.getStatus() == OrderStatus.CANCELLED
                                || o.getStatus() == OrderStatus.REJECTED);
                if (wholeGroupCancelled) {
                    tasks.addAll(cancellationOrchestrator.scheduleVoucherRelease(
                            all.get(0).getUserId(), orderId, "PAYMENT_FAILED"));
                }
                return new PaymentFailureCancellation(all, tasks);
            }
            if (order.getStatus() == OrderStatus.PENDING) {
                Order cancelled = cancelSingleOnPaymentFailure(order, errorCode, reason);
                tasks.addAll(schedulePaymentFailureCancellation(cancelled, failureReason,
                        cancelled.getOrderId()));
                return new PaymentFailureCancellation(List.of(cancelled), tasks);
            }
            return new PaymentFailureCancellation(
                    List.of(cancelSingleOnPaymentFailure(order, errorCode, reason)), List.of());
        });
        cancellationOrchestrator.executeScheduledCancellation(outcome.cancellationTasks());
        return outcome.all().get(0);
    }

    private List<CompensationTaskPort.Task> schedulePaymentFailureCancellation(Order saved,
            String failureReason, String voucherOrderId) {
        String reasonCode = saved.getReasonCode() == null
                ? "PAYMENT_FAILED"
                : saved.getReasonCode();
        return cancellationOrchestrator.scheduleCancellation(
                saved, reasonCode, failureReason, "payment-failed", true, voucherOrderId);
    }

    private Order cancelSingleOnPaymentFailure(Order order, String errorCode, String reason) {
        if (order.getStatus() != OrderStatus.PENDING) {
            log.info("Skipping payment-failure cancel for order {}: status is {}",
                    order.getOrderId(), order.getStatus());
            return order;
        }
        String reasonCode = "PAYMENT_TIMEOUT".equalsIgnoreCase(errorCode)
                ? "PAYMENT_TIMEOUT"
                : "PAYMENT_FAILED";
        order.autoCancel(reasonCode, clock.instant());
        Order persisted = orderPersistencePort.save(order);
        eventPublisher.publish(order.pullEvents());
        integrationEventPublisher.publishOrderCancelled(persisted.getOrderId(), reasonCode,
                reason == null ? errorCode : reason,
                OrderingIntegrationEventPublisherPort.CancellationKind.AUTO_CANCELLED);
        return persisted;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Order rejectByMerchant(RejectOrderCommand command) {
        CancellationResult result = transactionTemplate.execute(status -> {
            String merchantId = requireMerchantIdForOwner(command.ownerId());
            Order order = ownedByMerchant(command.orderId(), merchantId);
            order.rejectByMerchant(merchantId, command.reason(), clock.instant());
            Order persisted = orderPersistencePort.save(order);
            eventPublisher.publish(order.pullEvents());
            integrationEventPublisher.publishOrderCancelled(persisted.getOrderId(), "MERCHANT_REJECTED",
                    command.reason(), OrderingIntegrationEventPublisherPort.CancellationKind.MERCHANT_REJECTED);
            enqueueRefundTaskIfPaid(persisted, persisted.getPaymentId(), null, null, "merchant rejected");
            List<CompensationTaskPort.Task> tasks = cancellationOrchestrator.scheduleCancellation(
                    persisted, "MERCHANT_REJECTED", command.reason(), "merchant-rejected", true);
            return new CancellationResult(persisted, tasks);
        });
        cancellationOrchestrator.executeScheduledCancellation(result.cancellationTasks());
        Order saved = result.order();
        refundIfPaid(saved, saved.getPaymentId(), null, null, "merchant rejected");
        return saved;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Order changeShippingInfo(ChangeShippingInfoCommand command) {
        Order snapshot = transactionTemplate.execute(status -> ownedByUser(command.orderId(), command.userId()));
        // A captured payment is locked to the old total; re-pricing would diverge from the gateway.
        if (snapshot.getPaymentId() != null) {
            throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                    "Cannot change shipping after payment has been initiated");
        }
        Money newFee = quoteShippingFee(snapshot.getOrderId(), snapshot.getMerchantId(),
                command.newAddress(), snapshot.getCurrency(), toParcels(snapshot),
                orderGoodsSubtotal(snapshot));
        return transactionTemplate.execute(status -> {
            Order order = ownedByUser(command.orderId(), command.userId());
            order.changeShippingInfo(command.newAddress(), newFee, clock.instant());
            Order saved = orderPersistencePort.save(order);
            eventPublisher.publish(order.pullEvents());
            return saved;
        });
    }

    public Order changeShippingAddress(ChangeShippingAddressCommand command) {
        Order snapshot = transactionTemplate.execute(status ->
                ownedByMerchant(command.orderId(), command.merchantId()));
        Money newFee;
        try {
            newFee = quoteShippingFee(snapshot.getOrderId(), snapshot.getMerchantId(),
                    command.newAddress(), snapshot.getCurrency(), toParcels(snapshot),
                    orderGoodsSubtotal(snapshot));
        } catch (RuntimeException ex) {
            log.warn("Shipping fee re-quote failed for order {}", snapshot.getOrderId(), ex);
            throw new OrderingException(OrderingErrorCode.SHIPPING_QUOTE_UNAVAILABLE);
        }
        return transactionTemplate.execute(status -> {
            Order order = ownedByMerchant(command.orderId(), command.merchantId());
            order.changeShippingInfo(command.newAddress(), newFee, clock.instant());
            Order saved = orderPersistencePort.save(order);
            eventPublisher.publish(order.pullEvents());
            return saved;
        });
    }

    private static String mapValue(Map<String, String> map, String key, String fallback) {
        return map != null && key != null && map.containsKey(key) ? map.get(key) : fallback;
    }

    private static String placementRequestHash(String userId,
            List<PlaceOrderHeadlessCommand.Line> lines, String platformVoucherCode,
            String shopVoucherCode, String shippingVoucherCode,
            Map<String, String> shopVoucherCodes, Map<String, String> notesByMerchant,
            Map<String, String> shippingServicesByMerchant, String paymentMethodId,
            String currency, ShippingAddress address) {
        String canonicalLines = lines.stream()
                .sorted(Comparator.comparing(PlaceOrderHeadlessCommand.Line::skuId))
                .map(line -> line.skuId() + ":" + line.qty())
                .collect(Collectors.joining(","));
        String canonicalVouchers = String.join("~",
                String.valueOf(platformVoucherCode), String.valueOf(shopVoucherCode),
                String.valueOf(shippingVoucherCode), String.valueOf(shopVoucherCodes),
                String.valueOf(notesByMerchant), String.valueOf(shippingServicesByMerchant));
        return Sha256Hasher.hexDigest(String.join("|",
                userId, canonicalLines, canonicalVouchers, String.valueOf(paymentMethodId),
                currency, String.valueOf(address)));
    }

    private static void validateVoucherDiscount(VoucherGateway.Discount discount, String orderCurrency) {
        if (discount.amount() == null || discount.amount().signum() < 0) {
            throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                    "Voucher returned an invalid discount amount");
        }
        if (discount.currency() == null || !discount.currency().equals(orderCurrency)) {
            throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                    "Voucher currency does not match order currency");
        }
    }

    /** A SKU without a weight rejects the quote; fees must come from real parcel data. */
    private List<ShippingGateway.Parcel> toParcels(
            List<PlaceOrderHeadlessCommand.Line> lines,
            Map<String, CatalogPricingGateway.SkuPricing> pricing) {
        List<ShippingGateway.Parcel> parcels = new ArrayList<>(lines.size());
        for (PlaceOrderHeadlessCommand.Line line : lines) {
            CatalogPricingGateway.SkuPricing sku = pricing.get(line.skuId());
            CatalogPricingGateway.SkuPricing.Parcel p = sku == null ? null : sku.parcel();
            if (p == null || !p.hasWeight()) {
                throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                        "SKU " + line.skuId() + " is missing its shipping weight");
            }
            int totalWeight = p.weightGram() * line.qty();
            parcels.add(new ShippingGateway.Parcel(
                    line.skuId(), totalWeight, p.lengthCm(), p.widthCm(), p.heightCm(), line.qty(),
                    sku.warehouseId()));
        }
        return parcels;
    }

    /** Item dims are not stored on the order, so re-resolve pricing to recover parcels. */
    private List<ShippingGateway.Parcel> toParcels(Order order) {
        List<String> skuIds = order.getItems().stream().map(OrderItem::skuId).toList();
        Map<String, CatalogPricingGateway.SkuPricing> pricing = catalogPricingGateway.resolve(skuIds);
        List<PlaceOrderHeadlessCommand.Line> lines = order.getItems().stream()
                .map(item -> new PlaceOrderHeadlessCommand.Line(item.skuId(), item.qty()))
                .toList();
        Map<String, String> warehouseBySku = new LinkedHashMap<>();
        for (OrderItem item : order.getItems()) {
            warehouseBySku.putIfAbsent(item.skuId(), item.warehouseId());
        }
        return toParcels(lines, pricing).stream()
                .map(p -> new ShippingGateway.Parcel(p.skuId(), p.weightGram(), p.lengthCm(),
                        p.widthCm(), p.heightCm(), p.qty(), warehouseBySku.get(p.skuId())))
                .toList();
    }

    private Money linesSubtotal(List<PlaceOrderHeadlessCommand.Line> lines,
            Map<String, CatalogPricingGateway.SkuPricing> pricing, String currency) {
        Money subtotal = Money.zero(currency);
        for (PlaceOrderHeadlessCommand.Line line : lines) {
            CatalogPricingGateway.SkuPricing sku = pricing.get(line.skuId());
            if (sku == null || sku.price() == null) {
                throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                        "SKU " + line.skuId() + " has no price for the subtotal");
            }
            subtotal = subtotal.add(Money.of(sku.price(), currency).multiply(line.qty()));
        }
        return subtotal;
    }

    private BigDecimal orderGoodsSubtotal(Order order) {
        BigDecimal subtotal = BigDecimal.ZERO;
        for (OrderItem item : order.items()) {
            subtotal = subtotal.add(item.unitPrice().amount()
                    .multiply(BigDecimal.valueOf(item.qty())));
        }
        return subtotal;
    }

    private Money quoteShippingFee(String orderId, String merchantId,
            ShippingAddress address, String currency,
            List<ShippingGateway.Parcel> parcels, BigDecimal goodsSubtotal) {
        return quoteShippingFee(orderId, merchantId, address, currency, parcels, goodsSubtotal, null);
    }

    private Money quoteShippingFee(String orderId, String merchantId,
            ShippingAddress address, String currency,
            List<ShippingGateway.Parcel> parcels, BigDecimal goodsSubtotal, String shippingService) {
        ShippingGateway.ShippingQuote quote = shippingService == null || shippingService.isBlank()
                ? shippingGateway.quote(orderId, merchantId, address, currency, parcels, goodsSubtotal)
                : shippingGateway.quote(orderId, merchantId, address, currency, parcels, goodsSubtotal,
                        shippingService);
        if (quote == null || quote.fee() == null || quote.currency() == null
                || quote.fee().signum() < 0 || !currency.equalsIgnoreCase(quote.currency())) {
            throw new OrderingException(OrderingErrorCode.ORDER_INVALID_STATE,
                    "Shipping quote is missing, negative, or uses a different currency");
        }
        return Money.of(quote.fee(), currency);
    }

    private void refundIfPaid(Order order, String paymentId, BigDecimal capturedAmount,
            String capturedCurrency, String reason) {
        if (paymentId == null) {
            return;
        }
        CompensationTaskPort.Task task = refundTask(order, paymentId, capturedAmount,
                capturedCurrency, reason);
        String idempotencyKey = "order:" + order.getOrderId() + ":refund:" + paymentId;
        try {
            paymentGateway.refund(paymentId, task.amount(), task.currency(), reason, idempotencyKey);
            completeCompensation(task.taskId());
        } catch (RuntimeException ex) {
            log.warn("Refund for order {} payment {} failed; retry task {} remains pending",
                    order.getOrderId(), paymentId, task.taskId(), ex);
        }
    }

    private void enqueueRefundTaskIfPaid(Order order, String paymentId, BigDecimal capturedAmount,
            String capturedCurrency, String reason) {
        if (paymentId == null) {
            return;
        }
        compensationTaskPort.enqueue(refundTask(order, paymentId, capturedAmount,
                capturedCurrency, reason));
    }

    private CompensationTaskPort.Task refundTask(Order order, String paymentId,
            BigDecimal capturedAmount, String capturedCurrency, String reason) {
        BigDecimal amount = capturedAmount != null ? capturedAmount : order.getTotalAmount().amount();
        String currency = capturedCurrency != null ? capturedCurrency : order.getCurrency();
        return new CompensationTaskPort.Task(
                "refund:" + order.getOrderId() + ":" + paymentId,
                CompensationTaskPort.Type.REFUND, paymentId,
                order.getUserId(), order.getOrderId(), reason, 0, amount, currency);
    }

    private void completeCompensation(String taskId) {
        try {
            compensationTaskPort.markCompleted(taskId);
        } catch (RuntimeException ex) {
            log.warn("Unable to mark compensation task {} completed", taskId, ex);
        }
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Order markShipped(ConfirmShippedCommand command) {
        ShipmentTransition transition = transactionTemplate.execute(status -> {
            Order order = required(command.orderId());
            if (order.getStatus() == OrderStatus.SHIPPED
                    || order.getStatus() == OrderStatus.COMPLETED) {
                return new ShipmentTransition(order, false);
            }
            order.markShipped(command.shipmentId(), clock.instant());
            return new ShipmentTransition(publishShipped(order, command.shipmentId()), true);
        });
        if (transition.shipped()) {
            commitReservationsBestEffort(transition.order());
            if (command.adminId() != null) {
                log.info("Admin {} marked order {} shipped (shipment {}): {}",
                        command.adminId(), command.orderId(), command.shipmentId(), command.reason());
            }
        }
        return transition.order();
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Order markShippedFromCarrier(String orderId, String shipmentId) {
        ShipmentTransition transition = transactionTemplate.execute(status -> {
            Order order = required(orderId);
            if (order.getStatus() == OrderStatus.SHIPPED
                    || order.getStatus() == OrderStatus.COMPLETED) {
                return new ShipmentTransition(order, false);
            }
            if (order.getStatus() != OrderStatus.PREPARING) {
                log.warn("Ignoring carrier dispatch for order {} in status {}", orderId, order.getStatus());
                return new ShipmentTransition(order, false);
            }
            order.markShipped(shipmentId, clock.instant());
            return new ShipmentTransition(publishShipped(order, shipmentId), true);
        });
        if (transition.shipped()) {
            commitReservationsBestEffort(transition.order());
        }
        return transition.order();
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Order completeFromCarrier(String orderId, String shipmentId) {
        boolean allDelivered = shippingGateway.allShipmentsDelivered(orderId);
        ShipmentTransition transition = transactionTemplate.execute(status -> {
            Order order = required(orderId);
            if (order.getStatus() == OrderStatus.COMPLETED) {
                return new ShipmentTransition(order, false);
            }
            boolean shippedNow = false;
            if (order.getStatus() == OrderStatus.PREPARING) {
                order.markShipped(shipmentId, clock.instant());
                shippedNow = true;
            } else if (order.getStatus() != OrderStatus.SHIPPED) {
                log.warn("Ignoring carrier delivery for order {} in status {}", orderId, order.getStatus());
                return new ShipmentTransition(order, false);
            }
            if (!allDelivered) {
                Order saved = orderPersistencePort.save(order);
                eventPublisher.publish(order.pullEvents());
                if (shippedNow) {
                    integrationEventPublisher.publishOrderShipped(saved.getOrderId(), shipmentId);
                }
                return new ShipmentTransition(saved, shippedNow);
            }
            order.complete(clock.instant());
            Order saved = orderPersistencePort.save(order);
            eventPublisher.publish(order.pullEvents());
            if (shippedNow) {
                integrationEventPublisher.publishOrderShipped(saved.getOrderId(), shipmentId);
            }
            integrationEventPublisher.publishOrderCompleted(saved.getOrderId());
            return new ShipmentTransition(saved, shippedNow);
        });
        if (transition.shipped()) {
            commitReservationsBestEffort(transition.order());
        }
        return transition.order();
    }

    private Order publishShipped(Order order, String shipmentId) {
        Order saved = orderPersistencePort.save(order);
        eventPublisher.publish(order.pullEvents());
        integrationEventPublisher.publishOrderShipped(saved.getOrderId(), shipmentId);
        return saved;
    }

    /**
     * Handles a carrier return (or a delivery failure that exhausted retries):
     * the order is cancelled and a prepaid order is refunded automatically.
     * COD orders are only cancelled because no money was collected.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void handleCarrierReturn(String orderId, String shipmentId, String reason) {
        String returnReason = reason == null || reason.isBlank()
                ? "Carrier returned shipment"
                : reason;
        CarrierReturnOutcome outcome = transactionTemplate.execute(status -> {
            Order order = orderPersistencePort.findByIdForUpdate(orderId).orElse(null);
            if (order == null) {
                log.warn("Ignoring carrier return for unknown order {}", orderId);
                return null;
            }
            if (order.getStatus() == OrderStatus.CANCELLED
                    || order.getStatus() == OrderStatus.REJECTED
                    || order.getStatus() == OrderStatus.COMPLETED) {
                return null;
            }
            if (order.getStatus() != OrderStatus.PREPARING
                    && order.getStatus() != OrderStatus.SHIPPED) {
                log.info("Ignoring carrier return for order {} in status {}",
                        orderId, order.getStatus());
                return null;
            }
            order.cancel("RETURNED_TO_SENDER", returnReason, clock.instant());
            Order persisted = orderPersistencePort.save(order);
            eventPublisher.publish(order.pullEvents());
            integrationEventPublisher.publishOrderCancelled(persisted.getOrderId(),
                    "RETURNED_TO_SENDER", returnReason,
                    OrderingIntegrationEventPublisherPort.CancellationKind.AUTO_CANCELLED);
            List<CompensationTaskPort.Task> cancellationTasks =
                    cancellationOrchestrator.scheduleCancellation(persisted, "RETURNED_TO_SENDER",
                            returnReason, null, false);

            boolean cod = persisted.getPaymentMethodId() == null
                    || "COD".equalsIgnoreCase(persisted.getPaymentMethodId());
            if (cod || persisted.getPaymentId() == null || persisted.getTotalAmount() == null) {
                return new CarrierReturnOutcome(persisted, null, null, null, null, null,
                        cancellationTasks);
            }
            BigDecimal refundAmount = persisted.getTotalAmount().amount();
            if (persisted.getShippingFee() != null) {
                refundAmount = refundAmount.subtract(persisted.getShippingFee().amount());
            }
            if (refundAmount.signum() <= 0) {
                return new CarrierReturnOutcome(persisted, null, null, null, null, null,
                        cancellationTasks);
            }
            String paymentId = persisted.getPaymentId();
            String refundReason = "carrier return: " + reason;
            String taskId = "refund:" + persisted.getOrderId() + ":" + paymentId;
            // Persist the refund intent in the same transaction as the
            // cancellation so a crash can never lose the refund.
            compensationTaskPort.enqueue(new CompensationTaskPort.Task(
                    taskId, CompensationTaskPort.Type.REFUND, paymentId,
                    persisted.getUserId(), persisted.getOrderId(), refundReason, 0,
                    refundAmount, persisted.getCurrency()));
            return new CarrierReturnOutcome(persisted, taskId, paymentId, refundAmount,
                    persisted.getCurrency(), refundReason, cancellationTasks);
        });
        if (outcome == null) {
            return;
        }
        cancellationOrchestrator.executeScheduledCancellation(outcome.cancellationTasks());
        if (outcome.taskId() != null) {
            String idempotencyKey = "order:" + outcome.order().getOrderId()
                    + ":refund:" + outcome.paymentId();
            try {
                paymentGateway.refund(outcome.paymentId(), outcome.refundAmount(),
                        outcome.currency(), outcome.reason(), idempotencyKey);
                completeCompensation(outcome.taskId());
            } catch (RuntimeException ex) {
                log.warn("Refund for carrier-returned order {} failed; retry task {} remains pending",
                        orderId, outcome.taskId(), ex);
            }
        }
        log.warn("Order {} was returned by carrier (shipment {}); stock restock requires manual handling",
                orderId, shipmentId);
    }

    private void commitReservationsBestEffort(Order order) {
        for (OrderItem item : order.items()) {
            if (item.reservationId() == null) {
                continue;
            }
            String taskId = "stock-commit:" + item.reservationId();
            enqueueCompensation(new CompensationTaskPort.Task(
                    taskId, CompensationTaskPort.Type.STOCK_COMMIT, item.reservationId(),
                    null, order.getOrderId(), "order-shipped", 0));
            try {
                stockReservationGateway.commit(item.reservationId());
                completeCompensation(taskId);
            } catch (RuntimeException ex) {
                log.warn("Stock commit for reservation {} failed; retry task {} remains pending",
                        item.reservationId(), taskId, ex);
            }
        }
    }

    public Order complete(ConfirmDeliveredCommand command) {
        Order order = required(command.orderId());
        order.complete(clock.instant());
        Order saved = orderPersistencePort.save(order);
        eventPublisher.publish(order.pullEvents());
        integrationEventPublisher.publishOrderCompleted(saved.getOrderId());
        if (command.adminId() != null) {
            log.info("Admin {} completed order {}: {}",
                    command.adminId(), saved.getOrderId(), command.reason());
        }
        return saved;
    }

    @Transactional(readOnly = true)
    public Order getForRequester(String orderId, String requesterUserId) {
        Order order = required(orderId);
        if (order.getUserId().equals(requesterUserId)) {
            return order;
        }
        String requesterMerchantId = merchantQueryPort.findMerchantIdByOwnerId(requesterUserId).orElse(null);
        if (requesterMerchantId != null && requesterMerchantId.equals(order.getMerchantId())) {
            return order;
        }
        throw new OrderingException(OrderingErrorCode.ORDER_FORBIDDEN);
    }

    @Transactional(readOnly = true)
    public List<Order> listByUser(String userId, int limit) {
        return orderPersistencePort.findByUser(userId, limit);
    }

    @Transactional(readOnly = true)
    public List<Order> listByUser(String userId, String statusFilter, int limit) {
        List<String> statuses = parseStatusFilter(statusFilter);
        if (statuses.isEmpty()) {
            return listByUser(userId, limit);
        }
        return orderPersistencePort.findByUserAndStatuses(userId, statuses, limit);
    }

    @Transactional(readOnly = true)
    public List<Order> listByMerchantOwner(String ownerId, String statusFilter, int limit) {
        String merchantId = requireMerchantIdForOwner(ownerId);
        List<String> statuses = parseStatusFilter(statusFilter);
        if (statuses.isEmpty()) {
            return orderPersistencePort.findByMerchant(merchantId, limit);
        }
        return orderPersistencePort.findByMerchantAndStatuses(merchantId, statuses, limit);
    }

    public record OrderPage(List<Order> content, long totalElements) {
    }

    @Transactional(readOnly = true)
    public OrderPage pageByUser(String userId, String statusFilter, int page, int limit) {
        List<String> statuses = parseStatusFilter(statusFilter);
        if (statuses.isEmpty()) {
            return new OrderPage(
                    orderPersistencePort.findByUser(userId, page, limit),
                    orderPersistencePort.countByUser(userId));
        }
        return new OrderPage(
                orderPersistencePort.findByUserAndStatuses(userId, statuses, page, limit),
                orderPersistencePort.countByUserAndStatuses(userId, statuses));
    }

    @Transactional(readOnly = true)
    public OrderPage pageByMerchantOwner(String ownerId, String statusFilter, int page, int limit) {
        String merchantId = requireMerchantIdForOwner(ownerId);
        List<String> statuses = parseStatusFilter(statusFilter);
        if (statuses.isEmpty()) {
            return new OrderPage(
                    orderPersistencePort.findByMerchant(merchantId, page, limit),
                    orderPersistencePort.countByMerchant(merchantId));
        }
        return new OrderPage(
                orderPersistencePort.findByMerchantAndStatuses(merchantId, statuses, page, limit),
                orderPersistencePort.countByMerchantAndStatuses(merchantId, statuses));
    }

    @Transactional(readOnly = true)
    public OrderPage searchMerchantPage(
            String ownerId,
            String statusFilter,
            String search,
            Instant from,
            Instant to,
            int page,
            int limit) {
        String merchantId = requireMerchantIdForOwner(ownerId);
        List<String> statuses = parseStatusFilter(statusFilter);
        return new OrderPage(
                orderPersistencePort.searchByMerchant(merchantId, statuses, search, from, to, page, limit),
                orderPersistencePort.countSearchByMerchant(merchantId, statuses, search, from, to));
    }

    /** Platform-wide search for the admin order board: every buyer and merchant, newest first. */
    @Transactional(readOnly = true)
    public OrderPage searchAdminPage(String statusFilter, String merchantId, String search,
            int page, int limit) {
        List<String> statuses = parseStatusFilter(statusFilter);
        return new OrderPage(
                orderPersistencePort.searchAdminOrders(statuses, merchantId, search, page, limit),
                orderPersistencePort.countSearchAdminOrders(statuses, merchantId, search));
    }

    @Transactional(readOnly = true)
    public Map<String, Long> countMerchantOrdersByStatus(String ownerId) {
        String merchantId = requireMerchantIdForOwner(ownerId);
        return orderPersistencePort.countByMerchantGroupByStatus(merchantId).stream()
                .collect(java.util.stream.Collectors.toMap(
                        OrderPersistencePort.OrderStatusCount::status,
                        OrderPersistencePort.OrderStatusCount::count));
    }

    @Transactional(readOnly = true)
    public MerchantOrderAnalyticsResult getMerchantAnalytics(String ownerId, LocalDate from, LocalDate to) {
        String merchantId = requireMerchantIdForOwner(ownerId);
        ZoneId zone = analyticsPolicy.zone();
        LocalDate safeTo = to == null ? clock.instant().atZone(zone).toLocalDate() : to;
        LocalDate safeFrom = from == null
                ? safeTo.minusDays(analyticsPolicy.merchantDefaultRangeDays() - 1L)
                : from;
        if (safeFrom.isAfter(safeTo)) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT);
        }

        var start = safeFrom.atStartOfDay(zone).toInstant();
        var endExclusive = safeTo.plusDays(1).atStartOfDay(zone).toInstant();
        List<OrderPersistencePort.OrderAnalyticsRow> rows = orderPersistencePort.findMerchantAnalyticsRows(merchantId, start,
                endExclusive);
        validateAnalyticsRange(safeFrom, safeTo);
        String currency = singleCurrency(rows.stream()
                .map(OrderPersistencePort.OrderAnalyticsRow::currency).toList());

        Map<LocalDate, DailyRevenueAccumulator> revenueByDate = new LinkedHashMap<>();
        for (LocalDate day = safeFrom; !day.isAfter(safeTo); day = day.plusDays(1)) {
            revenueByDate.put(day, new DailyRevenueAccumulator());
        }

        Map<String, Long> statusCounts = new LinkedHashMap<>();
        for (OrderStatus status : OrderStatus.values()) {
            statusCounts.put(status.name(), 0L);
        }

        long completedOrders = 0;
        BigDecimal totalRevenue = BigDecimal.ZERO;

        for (OrderPersistencePort.OrderAnalyticsRow row : rows) {
            String status = row.status();
            statusCounts.merge(status, 1L, Long::sum);
            if (!OrderStatus.COMPLETED.name().equals(status)) {
                continue;
            }

            LocalDate orderDate = row.createdAt().atZone(zone).toLocalDate();
            DailyRevenueAccumulator accumulator = revenueByDate.get(orderDate);
            if (accumulator == null) {
                continue;
            }
            BigDecimal amount = row.totalAmount() == null ? BigDecimal.ZERO : row.totalAmount();
            accumulator.add(amount);
            totalRevenue = totalRevenue.add(amount);
            completedOrders++;
        }

        List<MerchantOrderAnalyticsResult.RevenuePoint> revenueTrend = revenueByDate.entrySet().stream()
                .map(entry -> new MerchantOrderAnalyticsResult.RevenuePoint(
                        entry.getKey(),
                        entry.getValue().revenue(),
                        entry.getValue().orders()))
                .toList();
        List<MerchantOrderAnalyticsResult.StatusCount> statusBreakdown = statusCounts.entrySet().stream()
                .filter(entry -> entry.getValue() > 0)
                .map(entry -> new MerchantOrderAnalyticsResult.StatusCount(entry.getKey(), entry.getValue()))
                .toList();

        return new MerchantOrderAnalyticsResult(
                safeFrom,
                safeTo,
                currency,
                totalRevenue,
                rows.size(),
                completedOrders,
                revenueTrend,
                statusBreakdown);
    }

    @Transactional(readOnly = true)
    public PlatformOrderAnalyticsResult getPlatformAnalytics(LocalDate from, LocalDate to) {
        ZoneId zone = analyticsPolicy.zone();
        LocalDate safeTo = to == null ? clock.instant().atZone(zone).toLocalDate() : to;
        LocalDate safeFrom = from == null
                ? safeTo.minusDays(analyticsPolicy.platformDefaultRangeDays() - 1L)
                : from;
        if (safeFrom.isAfter(safeTo)) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT);
        }

        var start = safeFrom.atStartOfDay(zone).toInstant();
        var endExclusive = safeTo.plusDays(1).atStartOfDay(zone).toInstant();
        List<OrderPersistencePort.PlatformAnalyticsRow> rows = orderPersistencePort.findPlatformAnalyticsRows(start,
                endExclusive);
        validateAnalyticsRange(safeFrom, safeTo);
        String currency = singleCurrency(rows.stream()
                .map(OrderPersistencePort.PlatformAnalyticsRow::currency).toList());

        Map<LocalDate, DailyRevenueAccumulator> revenueByDate = new LinkedHashMap<>();
        for (LocalDate day = safeFrom; !day.isAfter(safeTo); day = day.plusDays(1)) {
            revenueByDate.put(day, new DailyRevenueAccumulator());
        }

        Map<String, Long> statusCounts = new LinkedHashMap<>();
        for (OrderStatus status : OrderStatus.values()) {
            statusCounts.put(status.name(), 0L);
        }

        Map<String, MerchantAccumulator> byMerchant = new LinkedHashMap<>();
        long completedOrders = 0;
        BigDecimal totalGmv = BigDecimal.ZERO;

        for (OrderPersistencePort.PlatformAnalyticsRow row : rows) {
            statusCounts.merge(row.status(), 1L, Long::sum);
            if (!OrderStatus.COMPLETED.name().equals(row.status())) {
                continue;
            }
            BigDecimal amount = row.totalAmount() == null ? BigDecimal.ZERO : row.totalAmount();
            LocalDate orderDate = row.createdAt().atZone(zone).toLocalDate();
            DailyRevenueAccumulator accumulator = revenueByDate.get(orderDate);
            if (accumulator != null) {
                accumulator.add(amount);
            }
            totalGmv = totalGmv.add(amount);
            completedOrders++;
            byMerchant.computeIfAbsent(row.merchantId(), id -> new MerchantAccumulator()).add(amount);
        }

        List<MerchantOrderAnalyticsResult.RevenuePoint> revenueTrend = revenueByDate.entrySet().stream()
                .map(entry -> new MerchantOrderAnalyticsResult.RevenuePoint(
                        entry.getKey(),
                        entry.getValue().revenue(),
                        entry.getValue().orders()))
                .toList();
        List<MerchantOrderAnalyticsResult.StatusCount> statusBreakdown = statusCounts.entrySet().stream()
                .filter(entry -> entry.getValue() > 0)
                .map(entry -> new MerchantOrderAnalyticsResult.StatusCount(entry.getKey(), entry.getValue()))
                .toList();
        List<PlatformOrderAnalyticsResult.TopMerchant> topMerchants = byMerchant.entrySet().stream()
                .map(entry -> new PlatformOrderAnalyticsResult.TopMerchant(
                        entry.getKey(),
                        entry.getValue().revenue(),
                        entry.getValue().orders()))
                .sorted((a, b) -> b.revenue().compareTo(a.revenue()))
                .limit(analyticsPolicy.topMerchantsLimit())
                .toList();

        return new PlatformOrderAnalyticsResult(
                safeFrom,
                safeTo,
                currency,
                totalGmv,
                rows.size(),
                completedOrders,
                revenueTrend,
                statusBreakdown,
                topMerchants);
    }

    @Transactional(readOnly = true)
    public List<TopProductResult> getMerchantTopProducts(String ownerId, LocalDate from, LocalDate to, int limit) {
        String merchantId = requireMerchantIdForOwner(ownerId);
        ZoneId zone = analyticsPolicy.zone();
        LocalDate safeTo = to == null ? clock.instant().atZone(zone).toLocalDate() : to;
        LocalDate safeFrom = from == null
                ? safeTo.minusDays(analyticsPolicy.merchantDefaultRangeDays() - 1L)
                : from;
        validateAnalyticsRange(safeFrom, safeTo);
        if (safeFrom.isAfter(safeTo)) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT);
        }
        int safeLimit = Math.min(Math.max(limit, 1), analyticsPolicy.maxTopProductsLimit());

        var start = safeFrom.atStartOfDay(zone).toInstant();
        var endExclusive = safeTo.plusDays(1).atStartOfDay(zone).toInstant();
        List<OrderPersistencePort.TopProductRow> rows = orderPersistencePort.findMerchantTopProductRows(merchantId, start,
                endExclusive);

        return rows.stream()
                .limit(safeLimit)
                .map(row -> new TopProductResult(row.skuId(), row.unitsSold(), row.revenue()))
                .toList();
    }

    private static final class MerchantAccumulator {
        private BigDecimal revenue = BigDecimal.ZERO;
        private long orders = 0;

        void add(BigDecimal amount) {
            revenue = revenue.add(amount);
            orders++;
        }

        BigDecimal revenue() {
            return revenue;
        }

        long orders() {
            return orders;
        }
    }

    private List<String> parseStatusFilter(String statusFilter) {
        if (statusFilter == null || statusFilter.isBlank()) {
            return List.of();
        }
        return Arrays.stream(statusFilter.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .map(this::parseOrderStatus)
                .distinct()
                .toList();
    }

    private String parseOrderStatus(String status) {
        try {
            return OrderStatus.valueOf(status).name();
        } catch (IllegalArgumentException ex) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT);
        }
    }

    Order required(String orderId) {
        return orderPersistencePort.findById(orderId)
                .or(() -> orderPersistencePort.findByIdOrOrderSn(orderId))
                .orElseThrow(() -> new OrderingException(OrderingErrorCode.ORDER_NOT_FOUND));
    }

    Order ownedByUser(String orderId, String userId) {
        Order order = required(orderId);
        if (!order.getUserId().equals(userId)) {
            throw new OrderingException(OrderingErrorCode.ORDER_FORBIDDEN);
        }
        return order;
    }

    Order ownedByMerchant(String orderId, String merchantId) {
        Order order = required(orderId);
        if (!order.getMerchantId().equals(merchantId)) {
            throw new OrderingException(OrderingErrorCode.ORDER_NOT_OWNED_BY_MERCHANT);
        }
        return order;
    }

    /**
     * The {@code @CurrentMerchantId} resolver already verified ownership, so this value is a
     * merchantId — not an owner id to look up again.
     */
    private String requireMerchantIdForOwner(String merchantId) {
        if (merchantId == null || merchantId.isBlank()) {
            throw new OrderingException(OrderingErrorCode.ORDER_NOT_OWNED_BY_MERCHANT,
                    "No merchant registered for the authenticated user");
        }
        return merchantId;
    }

    private void releaseReservations(List<StockReservationGateway.Reservation> reservations, String reason) {
        for (StockReservationGateway.Reservation r : reservations) {
            try {
                stockReservationGateway.release(r.reservationId(), reason);
            } catch (Exception ex) {
                log.warn("Failed to release reservation {} during compensation: {}", r.reservationId(),
                        ex.getMessage());
                enqueueReservationRelease(r.reservationId(), reason);
            }
        }
    }

    private void validatePaymentSelection(String gateway, String paymentMethodId) {
        boolean cod = gateway == null || "COD".equalsIgnoreCase(gateway);
        boolean hasPaymentMethod = paymentMethodId != null && !paymentMethodId.isBlank();
        if (!cod && !hasPaymentMethod) {
            throw new OrderingException(OrderingErrorCode.ORDER_PAYMENT_FAILED,
                    "A payment method is required for gateway " + gateway);
        }
        if (cod && hasPaymentMethod && !"COD".equalsIgnoreCase(paymentMethodId)) {
            throw new OrderingException(OrderingErrorCode.ORDER_PAYMENT_FAILED,
                    "COD gateway requires a COD payment method");
        }
    }

    private String singleCurrency(java.util.List<String> currencies) {
        var distinct = currencies.stream()
                .filter(c -> c != null && !c.isBlank())
                .map(String::toUpperCase)
                .distinct()
                .toList();
        if (distinct.size() > 1) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "Analytics range contains multiple currencies: " + distinct);
        }
        return distinct.isEmpty() ? orderDefaultsPolicy.defaultCurrency() : distinct.getFirst();
    }

    private void validateAnalyticsRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)
                || java.time.temporal.ChronoUnit.DAYS.between(from, to) > 366) {
            throw new OrderingException(OrderingErrorCode.INVALID_ARGUMENT,
                    "Analytics range must be between 1 and 367 days");
        }
    }

    private void compensateFailedPlacement(String orderId,
            List<StockReservationGateway.Reservation> reservations) {
        releaseFlashSaleBestEffort(orderId);
        // Voucher apply ran inside the rolled-back transaction, so its slot is already restored.
        releaseReservations(reservations, "order-placement-failed");
    }

    private void releaseFlashSaleBestEffort(String orderId) {
        try {
            flashSaleQueryPort.release(orderId);
        } catch (RuntimeException ex) {
            log.error("Failed to release flash-sale allocation for order {}", orderId, ex);
            enqueueCompensation(new CompensationTaskPort.Task(
                    "flash-sale-release:" + orderId,
                    CompensationTaskPort.Type.FLASH_SALE_RELEASE,
                    orderId, null, orderId, "order-placement-failed", 0));
        }
    }

    private void enqueueReservationRelease(String reservationId, String reason) {
        enqueueCompensation(new CompensationTaskPort.Task(
                "reservation-release:" + reservationId,
                CompensationTaskPort.Type.RESERVATION_RELEASE,
                reservationId, null, null, reason, 0));
    }

    private void enqueueCompensation(CompensationTaskPort.Task task) {
        try {
            compensationTaskPort.enqueue(task);
        } catch (RuntimeException persistenceFailure) {
            log.error("Unable to persist compensation task {}", task.taskId(), persistenceFailure);
        }
    }

    public OrderStatus statusOf(String orderId) {
        return required(orderId).getStatus();
    }

    private record ShipmentTransition(Order order, boolean shipped) {
    }

    private record CancellationResult(Order order, List<CompensationTaskPort.Task> cancellationTasks) {
    }

    private record PaymentFailureCancellation(List<Order> all,
            List<CompensationTaskPort.Task> cancellationTasks) {
    }

    private static final class DailyRevenueAccumulator {
        private BigDecimal revenue = BigDecimal.ZERO;
        private long orders;

        void add(BigDecimal amount) {
            revenue = revenue.add(amount);
            orders++;
        }

        BigDecimal revenue() {
            return revenue;
        }

        long orders() {
            return orders;
        }
    }
}
