package com.aionn.recommendation.application.dto.product;

import java.math.BigDecimal;
import java.util.List;







public record ProductAttributes(
        String productId,
        String name,
        String brandId,
        List<String> categoryIds,
        List<String> skuIds,
        String imageUrl,
        BigDecimal priceFrom,
        BigDecimal originalPriceFrom,
        String currency,
        Double rating,
        Long reviewCount,
        Long soldCount,
        String provinceCode,
        String provinceName) {

    public ProductAttributes(
            String productId,
            String name,
            String brandId,
            List<String> categoryIds,
            List<String> skuIds,
            String imageUrl,
            BigDecimal priceFrom,
            BigDecimal originalPriceFrom,
            String currency) {
        this(productId, name, brandId, categoryIds, skuIds, imageUrl, priceFrom,
                originalPriceFrom, currency, null, null, 0L, null, null);
    }

    public ProductAttributes(
            String productId,
            String name,
            String brandId,
            List<String> categoryIds,
            List<String> skuIds,
            String imageUrl,
            BigDecimal priceFrom,
            BigDecimal originalPriceFrom,
            String currency,
            Double rating,
            Long reviewCount,
            Long soldCount) {
        this(productId, name, brandId, categoryIds, skuIds, imageUrl, priceFrom,
                originalPriceFrom, currency, rating, reviewCount, soldCount, null, null);
    }

    public ProductAttributes {
        categoryIds = categoryIds == null ? List.of() : List.copyOf(categoryIds);
        skuIds = skuIds == null ? List.of() : List.copyOf(skuIds);
    }
}
