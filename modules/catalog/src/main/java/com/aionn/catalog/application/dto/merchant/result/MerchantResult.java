package com.aionn.catalog.application.dto.merchant.result;

import java.time.Instant;

public record MerchantResult(
        String merchantId,
        String ownerId,
        String name,
        String logoUrl,
        String description,
        String provinceCode,
        String provinceName,
        String businessType,
        String taxCode,
        String pickupAddress,
        String contactPhone,
        Instant sellerTermsAcceptedAt,
        String status,
        Instant createdAt,
        Instant updatedAt) {
}
