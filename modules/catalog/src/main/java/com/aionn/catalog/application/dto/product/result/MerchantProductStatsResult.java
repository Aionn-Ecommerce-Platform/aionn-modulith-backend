package com.aionn.catalog.application.dto.product.result;

public record MerchantProductStatsResult(
        long total,
        long published,
        long variants,
        long sold) {
}
