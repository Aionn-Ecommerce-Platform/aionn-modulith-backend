package com.aionn.catalog.infrastructure.persistence.adapter.product;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import com.aionn.catalog.application.port.out.product.ProductPersistencePort;
import com.aionn.catalog.domain.model.Product;
import com.aionn.catalog.domain.exception.CatalogErrorCode;
import com.aionn.catalog.domain.exception.CatalogException;
import com.aionn.catalog.domain.valueobject.ProductStatus;
import com.aionn.catalog.infrastructure.persistence.entity.ProductEntity;
import com.aionn.catalog.infrastructure.persistence.mapper.ProductDomainMapper;
import com.aionn.catalog.infrastructure.persistence.repository.product.ProductRepository;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import lombok.RequiredArgsConstructor;
import org.springframework.data.core.TypedPropertyPath;
import org.springframework.dao.DataIntegrityViolationException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class ProductPersistenceAdapter implements ProductPersistencePort {

    private final ProductRepository jpa;
    private final ProductDomainMapper mapper;
    private final JsonMapper jsonMapper;

    @Override
    public Product save(Product product) {
        var entity = mapper.toEntity(product);
        try {
            var saved = jpa.save(entity);
            return mapper.toDomain(saved);
        } catch (DataIntegrityViolationException ex) {
            if (isSkuConstraintViolation(ex)) {
                throw new CatalogException(CatalogErrorCode.PRODUCT_VARIANT_DUPLICATE,
                        "A product variant with this SKU already exists");
            }
            throw ex;
        }
    }

    @Override
    public Optional<Product> findById(String productId) {
        return jpa.findById(productId).map(mapper::toDomain);
    }

    @Override
    public List<Product> findAllByIds(Collection<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return List.of();
        }
        return jpa.findAllById(productIds).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Product> listByMerchant(String merchantId, OffsetPagination pagination) {
        return jpa.findByMerchantId(merchantId,
                PageRequest.of(pagination.page(), pagination.size(),
                        Sort.by(Sort.Direction.DESC, TypedPropertyPath.path(ProductEntity::getCreatedAt))
                                .and(Sort.by(Sort.Direction.ASC, TypedPropertyPath.path(ProductEntity::getProductId)))))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Product> searchByMerchant(
            String merchantId,
            String search,
            ProductStatus status,
            List<String> categoryIds,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            String sort,
            OffsetPagination pagination) {
        String normalizedSearch = search == null || search.isBlank() ? null : search.trim().toLowerCase();
        String pattern = normalizedSearch == null ? null : "%" + normalizedSearch + "%";
        String categoryCsv = categoryIds == null ? "" : String.join(",", categoryIds);
        String normalizedSort = sort == null ? "NEWEST" : sort;
        return jpa.searchMerchantProducts(
                        merchantId,
                        status == null ? null : status.name(),
                        pattern,
                        categoryCsv,
                        minPrice,
                        maxPrice,
                        normalizedSort,
                        pagination.size(),
                        pagination.offset())
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countSearchByMerchant(
            String merchantId,
            String search,
            ProductStatus status,
            List<String> categoryIds,
            BigDecimal minPrice,
            BigDecimal maxPrice) {
        String normalizedSearch = search == null || search.isBlank() ? null : search.trim().toLowerCase();
        String pattern = normalizedSearch == null ? null : "%" + normalizedSearch + "%";
        String categoryCsv = categoryIds == null ? "" : String.join(",", categoryIds);
        return jpa.countSearchMerchantProducts(
                merchantId,
                status == null ? null : status.name(),
                pattern,
                categoryCsv,
                minPrice,
                maxPrice);
    }

    @Override
    public long countVariantsByMerchant(String merchantId) {
        return jpa.countVariantsByMerchant(merchantId);
    }

    @Override
    public long sumSoldCountByMerchant(String merchantId) {
        return jpa.sumSoldCountByMerchant(merchantId);
    }

    @Override
    public long countByMerchant(String merchantId) {
        return jpa.countByMerchantId(merchantId);
    }

    @Override
    public long countByMerchantExcludingStatus(String merchantId, ProductStatus status) {
        return jpa.countByMerchantIdAndStatusNot(merchantId, status.name());
    }

    @Override
    public long countByMerchantAndStatus(String merchantId, ProductStatus status) {
        return jpa.countByMerchantIdAndStatus(merchantId, status.name());
    }

    @Override
    public List<Product> listByStatus(ProductStatus status, OffsetPagination pagination) {
        return jpa.findByStatus(status.name(),
                PageRequest.of(pagination.page(), pagination.size(),
                        Sort.by(Sort.Direction.DESC, TypedPropertyPath.path(ProductEntity::getCreatedAt))
                                .and(Sort.by(Sort.Direction.ASC, TypedPropertyPath.path(ProductEntity::getProductId)))))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByStatus(ProductStatus status) {
        return jpa.countByStatus(status.name());
    }

    @Override
    public List<Product> listByStatus(ProductStatus status, String search, OffsetPagination pagination) {
        String normalized = normalizeSearch(search);
        if (normalized == null) {
            return listByStatus(status, pagination);
        }
        return jpa.searchByStatus(status.name(), normalized,
                PageRequest.of(pagination.page(), pagination.size(),
                        Sort.by(Sort.Direction.DESC, TypedPropertyPath.path(ProductEntity::getCreatedAt))
                                .and(Sort.by(Sort.Direction.ASC, TypedPropertyPath.path(ProductEntity::getProductId)))))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByStatus(ProductStatus status, String search) {
        String normalized = normalizeSearch(search);
        if (normalized == null) {
            return countByStatus(status);
        }
        return jpa.countByStatusAndSearch(status.name(), normalized);
    }

    private static String normalizeSearch(String search) {
        return search == null || search.isBlank() ? null : search.trim();
    }

    @Override
    public List<Product> findAllBySkuIds(Collection<String> skuIds) {
        if (skuIds == null || skuIds.isEmpty()) {
            return List.of();
        }
        return jpa.findAllBySkuIdIn(skuIds).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public boolean existsByBrandIdAndStatus(String brandId, ProductStatus status) {
        return jpa.existsByBrandIdAndStatus(brandId, status.name());
    }

    @Override
    public boolean existsByCategoryId(String categoryId) {
        return jpa.existsByCategoryId(categoryId);
    }

    @Override
    public List<Product> findRelatedProducts(String productId, String brandId, List<String> categoryIds, int limit) {
        List<String> safeCategoryIds = (categoryIds == null || categoryIds.isEmpty()) ? List.of("") : categoryIds;
        return jpa.findRelatedProducts(productId, brandId, safeCategoryIds, limit).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Product> findPopularProducts(int limit) {
        return jpa.findPopularProducts(limit).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Product> findPersonalizedProducts(List<String> categoryIds, List<String> brandIds, int limit) {
        List<String> safeCategoryIds = (categoryIds == null || categoryIds.isEmpty()) ? List.of("") : categoryIds;
        List<String> safeBrandIds = (brandIds == null || brandIds.isEmpty()) ? List.of("") : brandIds;
        return jpa.findPersonalizedProducts(safeCategoryIds, safeBrandIds, limit).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Product> findPublished(int limit, int offset) {
        int safeLimit = Math.max(1, limit);
        int safeOffset = Math.max(0, offset);
        return jpa.findPublishedRaw(safeLimit, safeOffset).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countPublished() {
        return jpa.countPublished();
    }

    @Override
    public List<Product> searchPublished(String query, int limit, int offset) {
        return searchPublished(query, null, null, limit, offset);
    }

    @Override
    public List<Product> searchPublished(String query, BigDecimal priceMin,
            BigDecimal priceMax, int limit, int offset) {
        String q = (query == null || query.isBlank()) ? null : query.trim();
        return jpa.searchPublished(q, priceMin, priceMax, Math.max(1, limit), Math.max(0, offset)).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countSearchPublished(String query) {
        String q = (query == null || query.isBlank()) ? null : query.trim();
        return jpa.countSearchPublished(q);
    }

    @Override
    public List<Product> findByIdsPreserveOrder(List<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return List.of();
        }
        Map<String, Product> byId = jpa.findAllById(productIds).stream()
                .map(mapper::toDomain)
                .collect(Collectors.toMap(Product::getProductId, p -> p, (a, b) -> a));
        return productIds.stream()
                .map(byId::get)
                .filter(Objects::nonNull)
                .toList();
    }

    private static boolean isSkuConstraintViolation(DataIntegrityViolationException exception) {
        Throwable current = exception;
        while (current != null) {
            if (current instanceof ConstraintViolationException violation) {
                return "product_variants_pkey".equalsIgnoreCase(violation.getConstraintName());
            }
            current = current.getCause();
        }
        return false;
    }

    @Override
    public FallbackPage searchFallback(FallbackFilter filter, OffsetPagination pagination) {
        String query = normalize(filter.query());
        String merchantId = normalize(filter.merchantId());
        String brands = csv(filter.brandIds());
        String categories = csv(filter.categoryIds());
        String attributesJson = jsonMapper.writeValueAsString(filter.attributes());
        String provinceCodes = csv(filter.provinceCodes());
        String status = (filter.status() == null ? ProductStatus.PUBLISHED : filter.status()).name();
        boolean onSale = Boolean.TRUE.equals(filter.onSale());
        List<Product> content = jpa.searchFallback(query, merchantId, status, brands, categories,
                        filter.priceMin(), filter.priceMax(), attributesJson, filter.ratingMin(), onSale,
                        provinceCodes, filter.sort().name(), pagination.size(), pagination.offset()).stream()
                .map(mapper::toDomain)
                .toList();
        long total = jpa.countFallback(query, merchantId, status, brands, categories,
                filter.priceMin(), filter.priceMax(), attributesJson, filter.ratingMin(), onSale,
                provinceCodes);
        return new FallbackPage(content, total);
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String csv(List<String> values) {
        return values == null || values.isEmpty() ? "" : String.join(",", values);
    }
}
