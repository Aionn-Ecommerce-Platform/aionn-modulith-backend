package com.aionn.ordering.infrastructure.persistence.adapter.order;

import java.math.BigDecimal;

import com.aionn.ordering.application.port.out.OrderPersistencePort;
import com.aionn.ordering.domain.model.Order;
import com.aionn.ordering.infrastructure.persistence.entity.OrderEntity;
import com.aionn.ordering.infrastructure.persistence.mapper.OrderDomainMapper;
import com.aionn.ordering.infrastructure.persistence.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class OrderPersistenceAdapter implements OrderPersistencePort {

    private final OrderRepository jpa;
    private final OrderDomainMapper mapper;

    @Override
    public Order save(Order order) {
        OrderEntity existing = jpa.findById(order.getOrderId()).orElse(null);
        OrderEntity entity = mapper.toEntity(order, existing);
        return mapper.toDomain(jpa.save(entity));
    }

    @Override
    public Optional<Order> findById(String orderId) {
        return jpa.findById(orderId).map(mapper::toDomain);
    }

    @Override
    public Optional<Order> findByIdForUpdate(String orderId) {
        return jpa.findByIdForUpdate(orderId).map(mapper::toDomain);
    }

    @Override
    public Optional<Order> findByIdOrOrderSn(String idOrSn) {
        if (idOrSn == null || idOrSn.isBlank()) {
            return Optional.empty();
        }
        return jpa.findByIdOrOrderSn(idOrSn.trim()).map(mapper::toDomain);
    }

    @Override
    public List<Order> findByParentOrderId(String parentOrderId) {
        if (parentOrderId == null || parentOrderId.isBlank()) {
            return List.of();
        }
        return jpa.findByParentOrderIdOrderByCreatedAtAsc(parentOrderId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Order> findByParentOrderIdForUpdate(String parentOrderId) {
        if (parentOrderId == null || parentOrderId.isBlank()) {
            return List.of();
        }
        return jpa.findByParentOrderIdForUpdate(parentOrderId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Order> findByUser(String userId, int limit) {
        return jpa.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, Math.max(1, limit))).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Order> findByUser(String userId, int page, int limit) {
        return jpa.findByUserIdOrderByCreatedAtDesc(userId,
                        PageRequest.of(Math.max(0, page), Math.max(1, limit))).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByUser(String userId) {
        return jpa.countByUserId(userId);
    }

    @Override
    public List<Order> findByUserAndStatuses(String userId, List<String> statuses, int limit) {
        return jpa.findByUserIdAndStatusInOrderByCreatedAtDesc(
                        userId,
                        statuses,
                        PageRequest.of(0, Math.max(1, limit)))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Order> findByUserAndStatuses(String userId, List<String> statuses, int page, int limit) {
        return jpa.findByUserIdAndStatusInOrderByCreatedAtDesc(
                        userId,
                        statuses,
                        PageRequest.of(Math.max(0, page), Math.max(1, limit)))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByUserAndStatuses(String userId, List<String> statuses) {
        return jpa.countByUserIdAndStatusIn(userId, statuses);
    }

    @Override
    public List<Order> findByMerchant(String merchantId, int limit) {
        return jpa.findByMerchantIdOrderByCreatedAtDesc(merchantId, PageRequest.of(0, Math.max(1, limit))).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Order> findByMerchant(String merchantId, int page, int limit) {
        return jpa.findByMerchantIdOrderByCreatedAtDesc(merchantId,
                        PageRequest.of(Math.max(0, page), Math.max(1, limit))).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByMerchant(String merchantId) {
        return jpa.countByMerchantId(merchantId);
    }

    @Override
    public List<Order> findByMerchantAndStatuses(String merchantId, List<String> statuses, int limit) {
        return jpa.findByMerchantIdAndStatusInOrderByCreatedAtDesc(
                        merchantId,
                        statuses,
                        PageRequest.of(0, Math.max(1, limit)))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Order> findByMerchantAndStatuses(String merchantId, List<String> statuses, int page, int limit) {
        return jpa.findByMerchantIdAndStatusInOrderByCreatedAtDesc(
                        merchantId,
                        statuses,
                        PageRequest.of(Math.max(0, page), Math.max(1, limit)))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByMerchantAndStatuses(String merchantId, List<String> statuses) {
        return jpa.countByMerchantIdAndStatusIn(merchantId, statuses);
    }

    @Override
    public List<Order> searchByMerchant(
            String merchantId,
            List<String> statuses,
            String search,
            Instant from,
            Instant to,
            int page,
            int limit) {
        String normalizedSearch = search == null || search.isBlank() ? null : search.trim().toLowerCase();
        boolean hasSearch = normalizedSearch != null;
        String pattern = hasSearch ? "%" + normalizedSearch + "%" : "";
        boolean hasStatuses = statuses != null && !statuses.isEmpty();
        Instant fromValue = from == null ? Instant.EPOCH : from;
        Instant toValue = to == null ? Instant.parse("9999-12-31T23:59:59Z") : to;
        return jpa.searchMerchantOrders(
                        merchantId,
                        hasStatuses,
                        hasStatuses ? statuses : List.of("__NONE__"),
                        hasSearch,
                        pattern,
                        fromValue,
                        toValue,
                        PageRequest.of(Math.max(0, page), Math.max(1, limit)))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countSearchByMerchant(
            String merchantId,
            List<String> statuses,
            String search,
            Instant from,
            Instant to) {
        String normalizedSearch = search == null || search.isBlank() ? null : search.trim().toLowerCase();
        boolean hasSearch = normalizedSearch != null;
        String pattern = hasSearch ? "%" + normalizedSearch + "%" : "";
        boolean hasStatuses = statuses != null && !statuses.isEmpty();
        Instant fromValue = from == null ? Instant.EPOCH : from;
        Instant toValue = to == null ? Instant.parse("9999-12-31T23:59:59Z") : to;
        return jpa.countSearchMerchantOrders(
                merchantId,
                hasStatuses,
                hasStatuses ? statuses : List.of("__NONE__"),
                hasSearch,
                pattern,
                fromValue,
                toValue);
    }

    @Override
    public List<Order> searchAdminOrders(
            List<String> statuses,
            String merchantId,
            String search,
            int page,
            int limit) {
        String normalizedSearch = normalizeAdminSearch(search);
        boolean hasSearch = normalizedSearch != null;
        String pattern = hasSearch ? "%" + normalizedSearch + "%" : "";
        boolean hasStatuses = statuses != null && !statuses.isEmpty();
        boolean hasMerchant = merchantId != null && !merchantId.isBlank();
        return jpa.searchAdminOrders(
                        hasStatuses,
                        hasStatuses ? statuses : List.of("__NONE__"),
                        hasMerchant,
                        hasMerchant ? merchantId.trim() : "__NONE__",
                        hasSearch,
                        pattern,
                        PageRequest.of(Math.max(0, page), Math.max(1, limit)))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countSearchAdminOrders(
            List<String> statuses,
            String merchantId,
            String search) {
        String normalizedSearch = normalizeAdminSearch(search);
        boolean hasSearch = normalizedSearch != null;
        String pattern = hasSearch ? "%" + normalizedSearch + "%" : "";
        boolean hasStatuses = statuses != null && !statuses.isEmpty();
        boolean hasMerchant = merchantId != null && !merchantId.isBlank();
        return jpa.countSearchAdminOrders(
                hasStatuses,
                hasStatuses ? statuses : List.of("__NONE__"),
                hasMerchant,
                hasMerchant ? merchantId.trim() : "__NONE__",
                hasSearch,
                pattern);
    }

    private static String normalizeAdminSearch(String search) {
        if (search == null || search.isBlank()) {
            return null;
        }
        String trimmed = search.trim();
        if (trimmed.matches("^\\+?[0-9][0-9\\s.-]*$")) {
            String digits = trimmed.replaceAll("\\D", "");
            if (digits.startsWith("84") && digits.length() > 9) {
                digits = digits.substring(2);
            } else if (digits.startsWith("0") && digits.length() > 9) {
                digits = digits.substring(1);
            }
            return digits.toLowerCase();
        }
        return trimmed.toLowerCase();
    }

    @Override
    public List<OrderStatusCount> countByMerchantGroupByStatus(String merchantId) {
        return jpa.countMerchantOrdersByStatus(merchantId).stream()
                .map(row -> new OrderStatusCount(row.getStatus(), row.getCount()))
                .toList();
    }

    @Override
    public List<OrderAnalyticsRow> findMerchantAnalyticsRows(String merchantId, Instant from, Instant to) {
        return jpa.findMerchantAnalyticsRows(merchantId, from, to).stream()
                .map(row -> new OrderAnalyticsRow(
                        row.getStatus(),
                        row.getTotalAmount(),
                        row.getCurrency(),
                        row.getCreatedAt()))
                .toList();
    }

    @Override
    public List<PlatformAnalyticsRow> findPlatformAnalyticsRows(Instant from, Instant to) {
        return jpa.findPlatformAnalyticsRows(from, to).stream()
                .map(row -> new PlatformAnalyticsRow(
                        row.getMerchantId(),
                        row.getStatus(),
                        row.getTotalAmount(),
                        row.getCurrency(),
                        row.getCreatedAt()))
                .toList();
    }

    @Override
    public List<TopProductRow> findMerchantTopProductRows(String merchantId, Instant from, Instant to) {
        return jpa.findMerchantTopProductRows(merchantId, from, to).stream()
                .map(row -> new TopProductRow(
                        row.getSkuId(),
                        row.getUnitsSold() == null ? 0L : row.getUnitsSold(),
                        row.getRevenue() == null ? BigDecimal.ZERO : row.getRevenue()))
                .toList();
    }

    @Override
    public List<String> findPendingOrderIdsOlderThan(Instant cutoff, int limit) {
        return jpa.findPendingOrderIdsOlderThan(cutoff, PageRequest.of(0, Math.max(1, limit)));
    }

    @Override
    public List<String> findPreparingOrderIdsUpdatedBefore(Instant cutoff, int limit) {
        return jpa.findPreparingOrderIdsUpdatedBefore(cutoff, PageRequest.of(0, Math.max(1, limit)));
    }
}
