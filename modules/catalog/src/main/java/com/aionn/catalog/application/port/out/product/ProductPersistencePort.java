package com.aionn.catalog.application.port.out.product;

import com.aionn.catalog.domain.model.Product;
import com.aionn.catalog.domain.valueobject.ProductStatus;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.math.BigDecimal;

public interface ProductPersistencePort {

    Product save(Product product);

    Optional<Product> findById(String productId);

    List<Product> findAllByIds(Collection<String> productIds);

    List<Product> listByMerchant(String merchantId, OffsetPagination pagination);

    List<Product> searchByMerchant(
            String merchantId,
            String search,
            ProductStatus status,
            List<String> categoryIds,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            String sort,
            OffsetPagination pagination);

    long countSearchByMerchant(
            String merchantId,
            String search,
            ProductStatus status,
            List<String> categoryIds,
            BigDecimal minPrice,
            BigDecimal maxPrice);

    long countVariantsByMerchant(String merchantId);

    long sumSoldCountByMerchant(String merchantId);

    long countByMerchant(String merchantId);

    long countByMerchantAndStatus(String merchantId, ProductStatus status);

    long countByMerchantExcludingStatus(String merchantId, ProductStatus status);

    List<Product> listByStatus(ProductStatus status, OffsetPagination pagination);

    long countByStatus(ProductStatus status);

    List<Product> listByStatus(ProductStatus status, String search, OffsetPagination pagination);

    long countByStatus(ProductStatus status, String search);

    List<Product> findAllBySkuIds(Collection<String> skuIds);

    boolean existsByBrandIdAndStatus(String brandId, ProductStatus status);

    boolean existsByCategoryId(String categoryId);

    List<Product> findRelatedProducts(String productId, String brandId, List<String> categoryIds, int limit);

    List<Product> findPopularProducts(int limit);

    List<Product> findPersonalizedProducts(List<String> categoryIds, List<String> brandIds, int limit);

    List<Product> findPublished(int limit, int offset);

    long countPublished();

    List<Product> searchPublished(String query, int limit, int offset);

    /**
     * Free-text + price-range search over published products. The price window is
     * pushed into the query so LIMIT/OFFSET paginates an already-filtered set —
     * required for cursor paging to be correct. A product matches when its
     * cheapest variant falls within [priceMin, priceMax]; null bounds = unbounded.
     */
    List<Product> searchPublished(String query, BigDecimal priceMin, BigDecimal priceMax, int limit, int offset);

    long countSearchPublished(String query);

    List<Product> findByIdsPreserveOrder(List<String> productIds);

    FallbackPage searchFallback(FallbackFilter filter, OffsetPagination pagination);

    record FallbackFilter(
            String query,
            String merchantId,
            ProductStatus status,
            List<String> brandIds,
            List<String> categoryIds,
            BigDecimal priceMin,
            BigDecimal priceMax,
            Map<String, List<String>> attributes,
            FallbackSort sort,
            Double ratingMin,
            Boolean onSale,
            List<String> provinceCodes) {
        public FallbackFilter {
            attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
            provinceCodes = provinceCodes == null ? List.of() : List.copyOf(provinceCodes);
            sort = sort == null ? FallbackSort.RELEVANCE : sort;
        }
    }

    enum FallbackSort { RELEVANCE, NEWEST, PRICE_ASC, PRICE_DESC, BEST_SELLER }

    record FallbackPage(List<Product> content, long totalElements) {
    }
}
