package com.aionn.ordering.application.port.out;

import com.aionn.ordering.domain.model.Order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OrderPersistencePort {

    Order save(Order order);

    Optional<Order> findById(String orderId);

    /** Pessimistic read lock for check-then-act transitions (approve/cancel). */
    Optional<Order> findByIdForUpdate(String orderId);

    Optional<Order> findByIdOrOrderSn(String idOrSn);

    /** All sub-orders belonging to a multi-merchant checkout group. */
    List<Order> findByParentOrderId(String parentOrderId);

    /** Pessimistic read lock for approving every sub-order of a group at once. */
    List<Order> findByParentOrderIdForUpdate(String parentOrderId);

    List<Order> findByUser(String userId, int limit);

    List<Order> findByUser(String userId, int page, int limit);

    long countByUser(String userId);

    List<Order> findByUserAndStatuses(String userId, List<String> statuses, int limit);

    List<Order> findByUserAndStatuses(String userId, List<String> statuses, int page, int limit);

    long countByUserAndStatuses(String userId, List<String> statuses);

    List<Order> findByMerchant(String merchantId, int limit);

    List<Order> findByMerchant(String merchantId, int page, int limit);

    long countByMerchant(String merchantId);

    List<Order> findByMerchantAndStatuses(String merchantId, List<String> statuses, int limit);

    List<Order> findByMerchantAndStatuses(String merchantId, List<String> statuses, int page, int limit);

    long countByMerchantAndStatuses(String merchantId, List<String> statuses);

    List<Order> searchByMerchant(
            String merchantId,
            List<String> statuses,
            String search,
            Instant from,
            Instant to,
            int page,
            int limit);

    long countSearchByMerchant(
            String merchantId,
            List<String> statuses,
            String search,
            Instant from,
            Instant to);

    List<Order> searchAdminOrders(
            List<String> statuses,
            String merchantId,
            String search,
            int page,
            int limit);

    long countSearchAdminOrders(
            List<String> statuses,
            String merchantId,
            String search);

    List<OrderStatusCount> countByMerchantGroupByStatus(String merchantId);

    record OrderStatusCount(String status, long count) {
    }

    List<OrderAnalyticsRow> findMerchantAnalyticsRows(String merchantId, Instant from, Instant to);

    List<PlatformAnalyticsRow> findPlatformAnalyticsRows(Instant from, Instant to);

    List<TopProductRow> findMerchantTopProductRows(String merchantId, Instant from, Instant to);

    /** Sweep: order ids still PENDING past the deadline (used by auto-cancel). */
    List<String> findPendingOrderIdsOlderThan(Instant cutoff, int limit);

    /** Sweep: PREPARING order ids whose last transition is older than the cutoff. */
    List<String> findPreparingOrderIdsUpdatedBefore(Instant cutoff, int limit);

    record OrderAnalyticsRow(
            String status,
            BigDecimal totalAmount,
            String currency,
            Instant createdAt) {
    }

    record PlatformAnalyticsRow(
            String merchantId,
            String status,
            BigDecimal totalAmount,
            String currency,
            Instant createdAt) {
    }

    record TopProductRow(
            String skuId,
            long unitsSold,
            BigDecimal revenue) {
    }
}
