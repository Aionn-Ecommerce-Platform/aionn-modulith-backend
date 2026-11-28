package com.aionn.payment.adapter.rest.dto.payout.response;

import java.math.BigDecimal;
import java.time.Instant;

public record CodReconciliationResponse(
        String codId,
        String orderId,
        String shipmentId,
        String merchantId,
        String trackingCode,
        BigDecimal expectedAmount,
        BigDecimal collectedAmount,
        BigDecimal carrierFee,
        BigDecimal netAmount,
        String currency,
        String status,
        String remittanceRef,
        String note,
        Instant remittedAt,
        Instant createdAt,
        Instant updatedAt) {
}
