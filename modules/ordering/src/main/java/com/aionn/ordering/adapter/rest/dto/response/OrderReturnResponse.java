package com.aionn.ordering.adapter.rest.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderReturnResponse(
        String returnId,
        String orderId,
        String userId,
        String merchantId,
        String reasonType,
        String reason,
        String evidenceUrl,
        List<String> evidenceUrls,
        BigDecimal refundAmount,
        String currency,
        String returnWarehouseId,
        String itemCondition,
        String rejectionReason,
        String status,
        Instant requestedAt,
        Instant decidedAt,
        Instant receivedAt,
        String recipientName,
        String recipientPhone,
        String refundStatus,
        int refundAttempts,
        String refundFailureReason) {

    public OrderReturnResponse(
            String returnId,
            String orderId,
            String userId,
            String merchantId,
            String reasonType,
            String reason,
            String evidenceUrl,
            List<String> evidenceUrls,
            BigDecimal refundAmount,
            String currency,
            String returnWarehouseId,
            String itemCondition,
            String rejectionReason,
            String status,
            Instant requestedAt,
            Instant decidedAt,
            Instant receivedAt,
            String recipientName,
            String recipientPhone) {
        this(returnId, orderId, userId, merchantId, reasonType, reason, evidenceUrl,
                evidenceUrls, refundAmount, currency, returnWarehouseId, itemCondition,
                rejectionReason, status, requestedAt, decidedAt, receivedAt, recipientName,
                recipientPhone, null, 0, null);
    }
}
