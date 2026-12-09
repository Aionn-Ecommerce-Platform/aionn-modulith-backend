package com.aionn.catalog.infrastructure.persistence.repository.review;

import org.springframework.data.repository.query.Param;

import com.aionn.catalog.infrastructure.persistence.entity.ProductReviewEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ProductReviewRepository extends JpaRepository<ProductReviewEntity, String> {

    boolean existsByUserIdAndOrderIdAndSkuId(String userId, String orderId, String skuId);

    boolean existsByUserIdAndProductId(String userId, String productId);

    Page<ProductReviewEntity> findByProductIdAndStatus(String productId, String status, Pageable pageable);

    long countByProductIdAndStatus(String productId, String status);

    Page<ProductReviewEntity> findByProductId(String productId, Pageable pageable);

    long countByProductId(String productId);

    Page<ProductReviewEntity> findByUserId(String userId, Pageable pageable);

    long countByUserId(String userId);

    @Query("SELECT r FROM ProductReviewEntity r WHERE r.productId IN "
            + "(SELECT p.productId FROM ProductEntity p WHERE p.merchantId = :merchantId) "
            + "AND (:replied IS NULL OR (:replied = true AND r.merchantReply IS NOT NULL) "
            + "OR (:replied = false AND r.merchantReply IS NULL)) "
            + "AND (:search IS NULL OR LOWER(r.content) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')) "
            + "OR LOWER(r.title) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')) "
            + "OR LOWER(r.productId) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')) "
            + "OR LOWER(r.skuId) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')) "
            + "OR EXISTS (SELECT 1 FROM ProductEntity p WHERE p.productId = r.productId "
            + "AND LOWER(p.name) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))))")
    Page<ProductReviewEntity> findByMerchantId(String merchantId, Boolean replied, String search, Pageable pageable);

    @Query("SELECT COUNT(r) FROM ProductReviewEntity r WHERE r.productId IN "
            + "(SELECT p.productId FROM ProductEntity p WHERE p.merchantId = :merchantId) "
            + "AND (:replied IS NULL OR (:replied = true AND r.merchantReply IS NOT NULL) "
            + "OR (:replied = false AND r.merchantReply IS NULL)) "
            + "AND (:search IS NULL OR LOWER(r.content) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')) "
            + "OR LOWER(r.title) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')) "
            + "OR LOWER(r.productId) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')) "
            + "OR LOWER(r.skuId) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')) "
            + "OR EXISTS (SELECT 1 FROM ProductEntity p WHERE p.productId = r.productId "
            + "AND LOWER(p.name) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))))")
    long countByMerchantId(String merchantId, Boolean replied, String search);

    Page<ProductReviewEntity> findByStatus(String status, Pageable pageable);

    long countByStatus(String status);

    @Query("SELECT r FROM ProductReviewEntity r WHERE "
            + "(:status IS NULL OR r.status = :status) "
            + "AND (:rating = 0 OR r.rating = :rating) "
            + "AND r.createdAt >= :fromDate "
            + "AND r.createdAt < :toDate "
            + "AND (:searchPattern IS NULL OR LOWER(r.content) LIKE :searchPattern "
            + "OR LOWER(r.title) LIKE :searchPattern "
            + "OR LOWER(r.productId) LIKE :searchPattern "
            + "OR LOWER(r.skuId) LIKE :searchPattern "
            + "OR LOWER(r.userId) LIKE :searchPattern "
            + "OR EXISTS (SELECT 1 FROM ProductEntity p WHERE p.productId = r.productId "
            + "AND LOWER(p.name) LIKE :searchPattern))")
    Page<ProductReviewEntity> searchAdminReviews(@Param("status") String status,
            @Param("rating") Integer rating,
            @Param("fromDate") java.time.Instant fromDate,
            @Param("toDate") java.time.Instant toDate,
            @Param("searchPattern") String searchPattern,
            Pageable pageable);

    @Query("SELECT COUNT(r) FROM ProductReviewEntity r WHERE "
            + "(:status IS NULL OR r.status = :status) "
            + "AND (:rating = 0 OR r.rating = :rating) "
            + "AND r.createdAt >= :fromDate "
            + "AND r.createdAt < :toDate "
            + "AND (:searchPattern IS NULL OR LOWER(r.content) LIKE :searchPattern "
            + "OR LOWER(r.title) LIKE :searchPattern "
            + "OR LOWER(r.productId) LIKE :searchPattern "
            + "OR LOWER(r.skuId) LIKE :searchPattern "
            + "OR LOWER(r.userId) LIKE :searchPattern "
            + "OR EXISTS (SELECT 1 FROM ProductEntity p WHERE p.productId = r.productId "
            + "AND LOWER(p.name) LIKE :searchPattern))")
    long countAdminReviews(@Param("status") String status,
            @Param("rating") Integer rating,
            @Param("fromDate") java.time.Instant fromDate,
            @Param("toDate") java.time.Instant toDate,
            @Param("searchPattern") String searchPattern);

    @Query("SELECT COALESCE(AVG(r.rating), 0.0) FROM ProductReviewEntity r WHERE r.productId = :productId AND r.status = 'VISIBLE'")
    double getAverageRating(String productId);

    @Query("SELECT AVG(r.rating) FROM ProductReviewEntity r WHERE r.status = 'VISIBLE'")
    Double getPlatformAverageRating();

    @Query("SELECT COUNT(r) FROM ProductReviewEntity r WHERE r.status = 'VISIBLE'")
    long countAllVisibleReviews();

    @Query("SELECT r.rating, COUNT(r) FROM ProductReviewEntity r WHERE r.productId = :productId AND r.status = 'VISIBLE' GROUP BY r.rating")
    List<Object[]> countRatingsGroupByRating(String productId);

    @Query("SELECT r.productId, COALESCE(AVG(r.rating), 0.0), COUNT(r) FROM ProductReviewEntity r WHERE r.productId IN :productIds AND r.status = 'VISIBLE' GROUP BY r.productId")
    List<Object[]> getRatingStatsByProductIds(@Param("productIds") List<String> productIds);

    @Query("""
            SELECT COALESCE(AVG(r.rating), 0.0), COUNT(r)
              FROM ProductReviewEntity r
             WHERE r.status = 'VISIBLE'
               AND r.productId IN (SELECT p.productId FROM ProductEntity p WHERE p.merchantId = :merchantId)
            """)
    List<Object[]> getMerchantRatingStats(@Param("merchantId") String merchantId);
}
