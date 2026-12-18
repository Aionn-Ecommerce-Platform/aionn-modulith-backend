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

    TokenInitResult initPaymentWithToken(
            String orderId,
            String userId,
            String paymentToken,
            String gatewayKind,
            String idempotencyKey,
            String returnUrl);

    // Initiates an async gateway payment that hands the buyer off to a hosted page (for example VNPay).
    TokenInitResult initRedirectPayment(
            String orderId,
            String userId,
            String gatewayKind,
            String idempotencyKey,
            String returnUrl);

    TokenInitResult syncTokenPayment(String paymentId, String userId);

    void refund(String paymentId, BigDecimal amount, String currency, String reason, String idempotencyKey);

    int cancelPendingForOrder(String orderId, String reasonCode, String reason);

    record InitResult(String paymentId, String redirectUrl, boolean captured) {
    }

    record TokenInitResult(
            String paymentId,
            String status,
            boolean captured,
            String redirectUrl,
            String clientSecret,
            String errorCode,
            String errorReason) {
    }
}
