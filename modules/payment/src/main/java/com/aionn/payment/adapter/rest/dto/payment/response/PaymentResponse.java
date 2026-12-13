package com.aionn.payment.adapter.rest.dto.payment.response;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentResponse(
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
        boolean refundEligible,
        String clientSecret) {

    public PaymentResponse(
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
        this(paymentId, orderId, userId, paymentMethodId, amount, refundedAmount, currency,
                gateway, status, transactionNo, invoiceUrl, errorCode, errorReason,
                createdAt, updatedAt, paidAt, failedAt, redirectUrl, refundEligible, null);
    }

    public PaymentResponse(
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
                createdAt, updatedAt, paidAt, failedAt, redirectUrl, false, null);
    }

    public PaymentResponse(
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
                createdAt, updatedAt, paidAt, failedAt, null, false, null);
    }
}
