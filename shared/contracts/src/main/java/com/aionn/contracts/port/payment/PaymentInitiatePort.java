package com.aionn.contracts.port.payment;

import java.math.BigDecimal;

public interface PaymentInitiatePort {

    InitResult initPayment(
            String orderId,
            String userId,
            String paymentMethodId,
            BigDecimal amount,
            String currency,
            String gatewayKind,
            String idempotencyKey);

    void refund(String paymentId, BigDecimal amount, String currency, String reason, String idempotencyKey);

    int cancelPendingForOrder(String orderId, String reasonCode, String reason);

    record InitResult(String paymentId, String redirectUrl, boolean captured) {
    }
}
