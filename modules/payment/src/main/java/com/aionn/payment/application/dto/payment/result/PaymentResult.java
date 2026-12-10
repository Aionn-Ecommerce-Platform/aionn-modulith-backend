package com.aionn.payment.application.dto.payment.result;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentResult(
                String paymentId,
                String orderId,
                String userId,
                String paymentMethodId,
                BigDecimal amount,
                BigDecimal refundedAmount,
                String currency,
                String gateway,
                String status,
                String transactionNo,
                String invoiceUrl,
                String errorCode,
                String errorReason,
                Instant createdAt,
                Instant updatedAt,
                Instant paidAt,
                Instant failedAt,
                String redirectUrl,
                boolean refundEligible) {

        public PaymentResult(
                        String paymentId,
                        String orderId,
                        String userId,
                        String paymentMethodId,
                        BigDecimal amount,
                        BigDecimal refundedAmount,
                        String currency,
                        String gateway,
                        String status,
                        String transactionNo,
                        String invoiceUrl,
                        String errorCode,
                        String errorReason,
                        Instant createdAt,
                        Instant updatedAt,
                        Instant paidAt,
                        Instant failedAt,
                        String redirectUrl) {
                this(paymentId, orderId, userId, paymentMethodId, amount, refundedAmount, currency,
                                gateway, status, transactionNo, invoiceUrl, errorCode, errorReason,
                                createdAt, updatedAt, paidAt, failedAt, redirectUrl, false);
        }

        public PaymentResult(
                        String paymentId,
                        String orderId,
                        String userId,
                        String paymentMethodId,
                        BigDecimal amount,
                        BigDecimal refundedAmount,
                        String currency,
                        String gateway,
                        String status,
                        String transactionNo,
                        String invoiceUrl,
                        String errorCode,
                        String errorReason,
                        Instant createdAt,
                        Instant updatedAt,
                        Instant paidAt,
                        Instant failedAt) {
                this(paymentId, orderId, userId, paymentMethodId, amount, refundedAmount, currency,
                                gateway, status, transactionNo, invoiceUrl, errorCode, errorReason,
                                createdAt, updatedAt, paidAt, failedAt, null, false);
        }

        public PaymentResult withRedirectUrl(String url) {
                return new PaymentResult(paymentId, orderId, userId, paymentMethodId, amount,
                                refundedAmount, currency, gateway, status, transactionNo, invoiceUrl,
                                errorCode, errorReason, createdAt, updatedAt, paidAt, failedAt, url,
                                refundEligible);
        }

        public PaymentResult withRefundEligible(boolean eligible) {
                return new PaymentResult(paymentId, orderId, userId, paymentMethodId, amount,
                                refundedAmount, currency, gateway, status, transactionNo, invoiceUrl,
                                errorCode, errorReason, createdAt, updatedAt, paidAt, failedAt,
                                redirectUrl, eligible);
        }
}
