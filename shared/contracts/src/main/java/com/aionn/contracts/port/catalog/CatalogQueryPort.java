package com.aionn.contracts.port.catalog;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Cross-service catalog query port. Returns flat, transport-friendly views so callers never see
// catalog domain types. Only purchasable products surface; the implementation filters taken-down ones.
public interface CatalogQueryPort {

        List<ProductView> search(SearchCriteria criteria);


        Optional<ProductView> findByProductOrSkuId(String id);


        LookupResult lookupByProductOrSkuIds(List<String> ids);


        record SearchCriteria(String query, int limit, BigDecimal minPrice, BigDecimal maxPrice, int offset) {
                public SearchCriteria(String query, int limit, BigDecimal minPrice, BigDecimal maxPrice) {
                        this(query, limit, minPrice, maxPrice, 0);
                }
        }

        record LookupResult(List<ProductView> products, List<String> notFound) {
        }

        record ProductView(
                        String productId,
                        String name,
                        String description,
                        List<String> imageUrls,
                        List<VariantView> variants,
                        RatingView rating) {
                public ProductView(String productId, String name, String description, List<String> imageUrls,
                                List<VariantView> variants) {
                        this(productId, name, description, imageUrls, variants, null);
                }
        }

        record RatingView(double average, long count) {
                public RatingView {
                        if (average < 0) {
                                average = 0;
                        }
                        if (count < 0) {
                                count = 0;
                        }
                }
        }

        record VariantView(
                        String skuId,
                        String displayName,
                        BigDecimal price,
                        BigDecimal originalPrice,
                        String currency,
                        boolean available,
                        Map<String, String> attributeValues,
                        ParcelView parcel) {
                public VariantView(String skuId, String displayName, BigDecimal price, String currency,
                                boolean available, Map<String, String> attributeValues) {
                        this(skuId, displayName, price, null, currency, available, attributeValues, null);
                }

                public VariantView(String skuId, String displayName, BigDecimal price, String currency,
                                boolean available, Map<String, String> attributeValues, ParcelView parcel) {
                        this(skuId, displayName, price, null, currency, available, attributeValues, parcel);
                }
        }


        record ParcelView(
                        Integer weightGram,
                        BigDecimal lengthCm,
                        BigDecimal widthCm,
                        BigDecimal heightCm) {
                public boolean hasWeight() {
                        return weightGram != null && weightGram > 0;
                }
        }
}
