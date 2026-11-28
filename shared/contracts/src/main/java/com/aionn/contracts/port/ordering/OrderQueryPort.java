package com.aionn.contracts.port.ordering;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderQueryPort {

    boolean hasOpenOrdersForMerchant(String merchantId);

    boolean hasOpenOrdersForUser(String userId);

    boolean hasOpenOrdersForSkus(java.util.Collection<String> skuIds);

    Optional<ReviewablePurchase> findReviewablePurchase(String userId, String orderId, String skuId);

    Optional<ReviewablePurchase> findLatestReviewablePurchase(
            String userId, Collection<String> skuIds);

    Optional<OrderSummary> findOrderSummary(String orderId);

    Optional<OrderPurchase> findOrderPurchase(String orderId);

    record OrderSummary(String orderId, String userId, String merchantId, BigDecimal totalAmount, String currency,
            String status, String paymentMethodId) {

        public OrderSummary(String orderId, String userId, String merchantId, BigDecimal totalAmount,
                String currency) {
            this(orderId, userId, merchantId, totalAmount, currency, null, null);
        }

        public OrderSummary(String orderId, String userId, String merchantId, BigDecimal totalAmount,
                String currency, String status) {
            this(orderId, userId, merchantId, totalAmount, currency, status, null);
        }
    }

    record OrderPurchase(String userId, List<String> skuIds) {
    }

    record ReviewablePurchase(String orderId, String skuId, Instant deliveredAt) {
    }
}
