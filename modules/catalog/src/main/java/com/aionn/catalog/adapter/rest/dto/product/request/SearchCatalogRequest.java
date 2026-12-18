package com.aionn.catalog.adapter.rest.dto.product.request;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;





public record SearchCatalogRequest(
        String q,
        String merchantId,
        List<String> categoryIds,
        List<String> brandIds,
        BigDecimal priceMin,
        BigDecimal priceMax,
        Double ratingMin,
        Boolean onSale,
        List<String> collectionIds,
        List<String> provinceCodes,
        String sort,
        int page,
        int size,
        Map<String, String> allParams) {
}
