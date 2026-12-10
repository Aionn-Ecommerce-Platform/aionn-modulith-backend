package com.aionn.catalog.infrastructure.persistence.repository.product;

import java.math.BigDecimal;

import com.aionn.catalog.infrastructure.persistence.entity.ProductEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ProductRepository extends JpaRepository<ProductEntity, String> {

  @Query("SELECT p.productId FROM ProductEntity p WHERE p.deletedAt IS NULL AND LOWER(p.name) LIKE :pattern")
  List<String> findIdsByName(@Param("pattern") String pattern, Pageable pageable);

  @EntityGraph(attributePaths = { "variants", "translations" })
  Page<ProductEntity> findByMerchantId(String merchantId, Pageable pageable);

  @Query(value = """
      SELECT p.* FROM products p
      LEFT JOIN product_sold_counters s ON s.product_id = p.product_id
      WHERE p.merchant_id = :merchantId
        AND (CAST(:status AS text) IS NOT NULL OR p.status <> 'DELETED')
        AND (CAST(:status AS text) IS NULL OR p.status = CAST(:status AS text))
        AND (CAST(:searchPattern AS text) IS NULL OR LOWER(p.name) LIKE CAST(:searchPattern AS text))
        AND (CAST(:categoryCsv AS text) = ''
             OR jsonb_exists_any(p.category_ids, string_to_array(CAST(:categoryCsv AS text), ',')))
        AND (CAST(:minPrice AS numeric) IS NULL
             OR (SELECT MIN(v.price) FROM product_variants v WHERE v.product_id = p.product_id) >= CAST(:minPrice AS numeric))
        AND (CAST(:maxPrice AS numeric) IS NULL
             OR (SELECT MIN(v.price) FROM product_variants v WHERE v.product_id = p.product_id) <= CAST(:maxPrice AS numeric))
      ORDER BY
        CASE WHEN CAST(:sort AS text) = 'BEST_SELLER' THEN COALESCE(s.sold_count, 0) END DESC NULLS LAST,
        CASE WHEN CAST(:sort AS text) = 'PRICE_ASC'
             THEN (SELECT MIN(v.price) FROM product_variants v WHERE v.product_id = p.product_id) END ASC NULLS LAST,
        CASE WHEN CAST(:sort AS text) = 'PRICE_DESC'
             THEN (SELECT MIN(v.price) FROM product_variants v WHERE v.product_id = p.product_id) END DESC NULLS LAST,
        p.created_at DESC,
        p.product_id ASC
      LIMIT :limit OFFSET :offset
      """, nativeQuery = true)
  List<ProductEntity> searchMerchantProducts(
      @Param("merchantId") String merchantId,
      @Param("status") String status,
      @Param("searchPattern") String searchPattern,
      @Param("categoryCsv") String categoryCsv,
      @Param("minPrice") BigDecimal minPrice,
      @Param("maxPrice") BigDecimal maxPrice,
      @Param("sort") String sort,
      @Param("limit") int limit,
      @Param("offset") int offset);

  @Query(value = """
      SELECT COUNT(*) FROM products p
      WHERE p.merchant_id = :merchantId
        AND (CAST(:status AS text) IS NOT NULL OR p.status <> 'DELETED')
        AND (CAST(:status AS text) IS NULL OR p.status = CAST(:status AS text))
        AND (CAST(:searchPattern AS text) IS NULL OR LOWER(p.name) LIKE CAST(:searchPattern AS text))
        AND (CAST(:categoryCsv AS text) = ''
             OR jsonb_exists_any(p.category_ids, string_to_array(CAST(:categoryCsv AS text), ',')))
        AND (CAST(:minPrice AS numeric) IS NULL
             OR (SELECT MIN(v.price) FROM product_variants v WHERE v.product_id = p.product_id) >= CAST(:minPrice AS numeric))
        AND (CAST(:maxPrice AS numeric) IS NULL
             OR (SELECT MIN(v.price) FROM product_variants v WHERE v.product_id = p.product_id) <= CAST(:maxPrice AS numeric))
      """, nativeQuery = true)
  long countSearchMerchantProducts(
      @Param("merchantId") String merchantId,
      @Param("status") String status,
      @Param("searchPattern") String searchPattern,
      @Param("categoryCsv") String categoryCsv,
      @Param("minPrice") BigDecimal minPrice,
      @Param("maxPrice") BigDecimal maxPrice);

  @Query("""
      SELECT COUNT(v) FROM ProductVariantEntity v
       WHERE v.product.merchantId = :merchantId
         AND v.product.status <> 'DELETED'
      """)
  long countVariantsByMerchant(@Param("merchantId") String merchantId);

  @Query("""
      SELECT COALESCE(SUM(s.soldCount), 0) FROM ProductSoldCounterEntity s
       WHERE s.productId IN (
         SELECT p.productId FROM ProductEntity p WHERE p.merchantId = :merchantId
       )
      """)
  long sumSoldCountByMerchant(@Param("merchantId") String merchantId);

  long countByMerchantId(String merchantId);

  long countByMerchantIdAndStatus(String merchantId, String status);

  long countByMerchantIdAndStatusNot(String merchantId, String status);

  @EntityGraph(attributePaths = { "variants", "translations" })
  Page<ProductEntity> findByStatus(String status, Pageable pageable);

  long countByStatus(String status);

  @EntityGraph(attributePaths = { "variants", "translations" })
  @Query("SELECT p FROM ProductEntity p WHERE p.status = :status "
      + "AND (:search IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%')) "
      + "OR LOWER(p.productId) LIKE LOWER(CONCAT('%', :search, '%')) "
      + "OR LOWER(p.merchantId) LIKE LOWER(CONCAT('%', :search, '%')))")
  Page<ProductEntity> searchByStatus(@Param("status") String status,
      @Param("search") String search,
      Pageable pageable);

  @Query("SELECT COUNT(p) FROM ProductEntity p WHERE p.status = :status "
      + "AND (:search IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%')) "
      + "OR LOWER(p.productId) LIKE LOWER(CONCAT('%', :search, '%')) "
      + "OR LOWER(p.merchantId) LIKE LOWER(CONCAT('%', :search, '%')))")
  long countByStatusAndSearch(@Param("status") String status, @Param("search") String search);

  @EntityGraph(attributePaths = { "variants", "translations" })
  @Query("SELECT DISTINCT p FROM ProductEntity p JOIN p.variants v WHERE v.skuId IN :skuIds")
  List<ProductEntity> findAllBySkuIdIn(Collection<String> skuIds);

  boolean existsByBrandIdAndStatus(String brandId, String status);

  @Query(value = "SELECT EXISTS (SELECT 1 FROM products WHERE category_ids @> to_jsonb(ARRAY[CAST(:categoryId AS text)]))", nativeQuery = true)
  boolean existsByCategoryId(String categoryId);

  @Query(value = """
      SELECT DISTINCT p.* FROM products p
      WHERE p.status = 'PUBLISHED'
        AND p.product_id != :productId
        AND (
          (p.brand_id IS NOT NULL AND :brandId IS NOT NULL AND p.brand_id = :brandId)
          OR EXISTS (
            SELECT 1 FROM jsonb_array_elements_text(p.category_ids) cat
            WHERE cat IN (:categoryIds)
          )
        )
      ORDER BY p.updated_at DESC
      LIMIT :limit
      """, nativeQuery = true)
  List<ProductEntity> findRelatedProducts(
      @Param("productId") String productId,
      @Param("brandId") String brandId,
      @Param("categoryIds") List<String> categoryIds,
      @Param("limit") int limit);

  @Query(value = """
      SELECT p.* FROM products p
      LEFT JOIN (
        SELECT r.product_id, AVG(r.rating) AS avg_rating, COUNT(r.review_id) AS review_count
        FROM product_reviews r
        WHERE r.status = 'VISIBLE'
        GROUP BY r.product_id
      ) rev ON p.product_id = rev.product_id
      WHERE p.status = 'PUBLISHED'
      ORDER BY COALESCE(rev.avg_rating, 0) DESC,
               COALESCE(rev.review_count, 0) DESC,
               p.updated_at DESC
      LIMIT :limit
      """, nativeQuery = true)
  List<ProductEntity> findPopularProducts(@Param("limit") int limit);

  @Query(value = """
      SELECT DISTINCT p.* FROM products p
      WHERE p.status = 'PUBLISHED'
        AND (
          (p.brand_id IS NOT NULL AND p.brand_id IN (:brandIds))
          OR EXISTS (
            SELECT 1 FROM jsonb_array_elements_text(p.category_ids) cat
            WHERE cat IN (:categoryIds)
          )
        )
      ORDER BY p.updated_at DESC
      LIMIT :limit
      """, nativeQuery = true)
  List<ProductEntity> findPersonalizedProducts(
      @Param("categoryIds") List<String> categoryIds,
      @Param("brandIds") List<String> brandIds,
      @Param("limit") int limit);

  @EntityGraph(attributePaths = { "variants", "translations" })
  @Query("""
      SELECT p FROM ProductEntity p
      WHERE p.status = 'PUBLISHED'
      ORDER BY p.updatedAt DESC
      """)
  List<ProductEntity> findPublished(Pageable pageable);

  @Query(value = """
      SELECT * FROM products
      WHERE status = 'PUBLISHED'
      ORDER BY updated_at DESC, product_id ASC
      LIMIT :limit OFFSET :offset
      """, nativeQuery = true)
  List<ProductEntity> findPublishedRaw(
      @Param("limit") int limit,
      @Param("offset") int offset);

  @Query(value = "SELECT COUNT(*) FROM products p WHERE p.status = 'PUBLISHED'", nativeQuery = true)
  long countPublished();

  @Query(value = """
      SELECT p.* FROM products p
      WHERE p.status = 'PUBLISHED'
        AND (:q IS NULL OR p.name ILIKE CONCAT('%', :q, '%'))
        AND (:minPrice IS NULL AND :maxPrice IS NULL OR EXISTS (
          SELECT 1 FROM product_variants v WHERE v.product_id = p.product_id
          GROUP BY v.product_id
          HAVING (:minPrice IS NULL OR MIN(v.price) >= :minPrice)
             AND (:maxPrice IS NULL OR MIN(v.price) <= :maxPrice)))
      ORDER BY p.updated_at DESC
      LIMIT :limit OFFSET :offset
      """, nativeQuery = true)
  List<ProductEntity> searchPublished(@Param("q") String q, @Param("minPrice") BigDecimal minPrice,
      @Param("maxPrice") BigDecimal maxPrice,
      @Param("limit") int limit, @Param("offset") int offset);

  @Query(value = """
      SELECT COUNT(*) FROM products p
      WHERE p.status = 'PUBLISHED'
        AND (:q IS NULL OR p.name ILIKE CONCAT('%', :q, '%'))
      """, nativeQuery = true)
  long countSearchPublished(@Param("q") String q);

  @Query(value = """
      SELECT p.* FROM products p
      WHERE p.status = :status
        AND (:q IS NULL OR p.name ILIKE CONCAT('%', :q, '%'))
        AND (:merchantId IS NULL OR p.merchant_id = :merchantId)
        AND (:provinceCodesCsv = '' OR p.merchant_id IN (
          SELECT m.merchant_id FROM merchants m
          WHERE m.province_code = ANY(string_to_array(:provinceCodesCsv, ','))))
        AND (:brandIdsCsv = '' OR p.brand_id = ANY(string_to_array(:brandIdsCsv, ',')))
        AND (:categoryIdsCsv = '' OR EXISTS (
          SELECT 1 FROM jsonb_array_elements_text(p.category_ids) category_id
          WHERE category_id = ANY(string_to_array(:categoryIdsCsv, ','))))
        AND ((:priceMin IS NULL AND :priceMax IS NULL) OR EXISTS (
          SELECT 1 FROM product_variants variant
          WHERE variant.product_id = p.product_id
            AND (:priceMin IS NULL OR variant.price >= :priceMin)
            AND (:priceMax IS NULL OR variant.price <= :priceMax)))
        AND (:attributesJson = '{}' OR NOT EXISTS (
          SELECT 1 FROM jsonb_each(CAST(:attributesJson AS jsonb)) requested
          WHERE NOT EXISTS (
            SELECT 1 FROM jsonb_array_elements_text(requested.value) allowed(value)
            WHERE p.attributes ->> requested.key = allowed.value)))
        AND (:ratingMin IS NULL OR COALESCE((
          SELECT AVG(review.rating) FROM product_reviews review
          WHERE review.product_id = p.product_id AND review.status = 'VISIBLE'), 0) >= :ratingMin)
        AND (:onSale = false OR EXISTS (
          SELECT 1 FROM product_variants variant
          WHERE variant.product_id = p.product_id
            AND variant.original_price IS NOT NULL
            AND variant.price IS NOT NULL
            AND variant.original_price > variant.price))
      ORDER BY
        CASE WHEN :sort = 'PRICE_ASC' THEN (SELECT MIN(v.price) FROM product_variants v WHERE v.product_id = p.product_id) END ASC NULLS LAST,
        CASE WHEN :sort = 'PRICE_DESC' THEN (SELECT MIN(v.price) FROM product_variants v WHERE v.product_id = p.product_id) END DESC NULLS LAST,
        CASE WHEN :sort = 'BEST_SELLER' THEN COALESCE((SELECT s.sold_count FROM product_sold_counters s WHERE s.product_id = p.product_id), 0) END DESC,
        CASE WHEN :sort = 'RELEVANCE' AND :q IS NOT NULL THEN
          CASE WHEN LOWER(p.name) = LOWER(:q) THEN 0 WHEN LOWER(p.name) LIKE CONCAT(LOWER(:q), '%') THEN 1 ELSE 2 END
        END ASC,
        p.updated_at DESC, p.product_id ASC
      LIMIT :limit OFFSET :offset
      """, nativeQuery = true)
  List<ProductEntity> searchFallback(
      @Param("q") String query,
      @Param("merchantId") String merchantId,
      @Param("status") String status,
      @Param("brandIdsCsv") String brandIdsCsv,
      @Param("categoryIdsCsv") String categoryIdsCsv,
      @Param("priceMin") BigDecimal priceMin,
      @Param("priceMax") BigDecimal priceMax,
      @Param("attributesJson") String attributesJson,
      @Param("ratingMin") Double ratingMin,
      @Param("onSale") boolean onSale,
      @Param("provinceCodesCsv") String provinceCodesCsv,
      @Param("sort") String sort,
      @Param("limit") int limit,
      @Param("offset") int offset);

  @Query(value = """
      SELECT COUNT(*) FROM products p
      WHERE p.status = :status
        AND (:q IS NULL OR p.name ILIKE CONCAT('%', :q, '%'))
        AND (:merchantId IS NULL OR p.merchant_id = :merchantId)
        AND (:provinceCodesCsv = '' OR p.merchant_id IN (
          SELECT m.merchant_id FROM merchants m
          WHERE m.province_code = ANY(string_to_array(:provinceCodesCsv, ','))))
        AND (:brandIdsCsv = '' OR p.brand_id = ANY(string_to_array(:brandIdsCsv, ',')))
        AND (:categoryIdsCsv = '' OR EXISTS (
          SELECT 1 FROM jsonb_array_elements_text(p.category_ids) category_id
          WHERE category_id = ANY(string_to_array(:categoryIdsCsv, ','))))
        AND ((:priceMin IS NULL AND :priceMax IS NULL) OR EXISTS (
          SELECT 1 FROM product_variants variant
          WHERE variant.product_id = p.product_id
            AND (:priceMin IS NULL OR variant.price >= :priceMin)
            AND (:priceMax IS NULL OR variant.price <= :priceMax)))
        AND (:attributesJson = '{}' OR NOT EXISTS (
          SELECT 1 FROM jsonb_each(CAST(:attributesJson AS jsonb)) requested
          WHERE NOT EXISTS (
            SELECT 1 FROM jsonb_array_elements_text(requested.value) allowed(value)
            WHERE p.attributes ->> requested.key = allowed.value)))
        AND (:ratingMin IS NULL OR COALESCE((
          SELECT AVG(review.rating) FROM product_reviews review
          WHERE review.product_id = p.product_id AND review.status = 'VISIBLE'), 0) >= :ratingMin)
        AND (:onSale = false OR EXISTS (
          SELECT 1 FROM product_variants variant
          WHERE variant.product_id = p.product_id
            AND variant.original_price IS NOT NULL
            AND variant.price IS NOT NULL
            AND variant.original_price > variant.price))
      """, nativeQuery = true)
  long countFallback(
      @Param("q") String query,
      @Param("merchantId") String merchantId,
      @Param("status") String status,
      @Param("brandIdsCsv") String brandIdsCsv,
      @Param("categoryIdsCsv") String categoryIdsCsv,
      @Param("priceMin") BigDecimal priceMin,
      @Param("priceMax") BigDecimal priceMax,
      @Param("attributesJson") String attributesJson,
      @Param("ratingMin") Double ratingMin,
      @Param("onSale") boolean onSale,
      @Param("provinceCodesCsv") String provinceCodesCsv);

  @Query("SELECT p.status AS status, COUNT(p) AS cnt FROM ProductEntity p GROUP BY p.status")
  List<ProductStatusCount> countGroupedByStatus();

  @Query(value = """
      SELECT cat AS categoryId, COUNT(*) AS cnt
      FROM products p, jsonb_array_elements_text(p.category_ids) cat
      WHERE p.status = 'PUBLISHED'
      GROUP BY cat
      ORDER BY cnt DESC
      LIMIT :limit
      """, nativeQuery = true)
  List<ProductCategoryCount> countPublishedByCategory(@Param("limit") int limit);

  interface ProductStatusCount {
    String getStatus();

    Long getCnt();
  }

  interface ProductCategoryCount {
    String getCategoryId();

    Long getCnt();
  }
}
