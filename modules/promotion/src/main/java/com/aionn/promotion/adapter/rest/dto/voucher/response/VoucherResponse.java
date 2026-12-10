package com.aionn.promotion.adapter.rest.dto.voucher.response;

import java.math.BigDecimal;
import java.time.Instant;

public record VoucherResponse(
        String voucherCode,
        String campaignId,
        String scope,
        String merchantId,
        String type,
        BigDecimal discountAmount,
        String currency,
        BigDecimal minOrderValue,
        int usageLimit,
        int usedCount,
        int reservedCount,
        boolean active,
        Instant validFrom,
        Instant validUntil,
        Instant createdAt,
        Instant updatedAt) {
}
