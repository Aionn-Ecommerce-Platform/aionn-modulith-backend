package com.aionn.payment.application.port.out;

import com.aionn.payment.domain.valueobject.PaymentGatewayKind;

import java.math.BigDecimal;


// One impl per provider (Stripe, VNPay), routed by {@link PaymentGatewayKind}.
public interface PaymentProviderClient {

        PaymentGatewayKind kind();

        // Async gateways return {@code authUrl} populated and {@code captured=false}.
        Authorization authorize(AuthorizationRequest request);

        // Rebuilds pending authorization handoff data (for example a Stripe 3DS challenge)
        // when an idempotent initiation request is replayed.
        default Authorization replayAuthorization(String transactionNo) {
                return null;
        }

        Refund refund(RefundRequest request);

        String generateInvoice(String paymentId, String orderId, BigDecimal amount, String currency);

        WebhookEvent verifyAndParse(String rawBody, String signatureHeader);

        record AuthorizationRequest(
                        String paymentId,
                        String orderId,
                        String userId,
                        String merchantId,
                        String paymentMethodToken,
                        BigDecimal amount,
                        String currency,
                        String idempotencyKey,
                        String returnUrl) {
        }

        record Authorization(
                        boolean captured,
                        String transactionNo,
                        String authUrl,
                        String declineCode,
                        String declineReason,
                        String clientSecret) {

                public Authorization(boolean captured, String transactionNo, String authUrl,
                                String declineCode, String declineReason) {
                        this(captured, transactionNo, authUrl, declineCode, declineReason, null);
                }
        }

        record ProviderStatus(
                        String status,
                        BigDecimal amount,
                        String currency,
                        String transactionNo,
                        String errorCode,
                        String errorReason) {
        }

        default ProviderStatus fetchStatus(String transactionNo) {
                return null;
        }

        // Stops an in-flight authorization so a later completion cannot capture.
        // Returns {@code true} when the provider confirms it is no longer payable.
        default boolean cancel(String transactionNo) {
                return false;
        }

        // Whether {@link #cancel(String)} can stop an in-flight authorization.
        default boolean supportsCancellation() {
                return false;
        }

        // Whether this gateway participates in the pending-payment timeout sweep.
        default boolean supportsTimeout() {
                return false;
        }

        // Local expiry window for gateways without a cancel API. The payment is
        // failed only after this window plus the scheduler's safety margin.
        default java.time.Duration localExpiryWindow() {
                return null;
        }

        record RefundRequest(
                        String paymentId,
                        String transactionNo,
                        BigDecimal amount,
                        String currency,
                        String reason,
                        String idempotencyKey,
                        java.time.Instant transactionDate) {

                public RefundRequest(
                                String paymentId,
                                String transactionNo,
                                BigDecimal amount,
                                String currency,
                                String reason,
                                String idempotencyKey) {
                        this(paymentId, transactionNo, amount, currency, reason, idempotencyKey, null);
                }
        }

        record Refund(boolean accepted, String refundTransactionNo, String declineReason) {
        }

        record WebhookEvent(
                        String type,
                        String paymentId,
                        String transactionNo,
                        BigDecimal amount,
                        String currency,
                        boolean success,
                        String errorCode,
                        String errorReason) {
        }
}
