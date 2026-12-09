package com.aionn.catalog.application.port.out.review;

import com.aionn.catalog.domain.model.ProductReview;
import com.aionn.catalog.domain.valueobject.ReviewStatus;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface ProductReviewPersistencePort {

    ProductReview save(ProductReview review);

    Optional<ProductReview> findById(String reviewId);

    boolean existsByUserIdAndOrderIdAndSkuId(String userId, String orderId, String skuId);

    boolean existsByUserIdAndProductId(String userId, String productId);

    List<ProductReview> findByProductIdAndStatus(String productId, ReviewStatus status, OffsetPagination pagination);

    long countByProductIdAndStatus(String productId, ReviewStatus status);

    List<ProductReview> findByProductId(String productId, OffsetPagination pagination);

    long countByProductId(String productId);

    List<ProductReview> findByUserId(String userId, OffsetPagination pagination);

    long countByUserId(String userId);

    List<ProductReview> findByMerchantId(String merchantId, Boolean replied, String search,
            OffsetPagination pagination);

    long countByMerchantId(String merchantId, Boolean replied, String search);

    List<ProductReview> findByStatus(ReviewStatus status, OffsetPagination pagination);

    long countByStatus(ReviewStatus status);

    List<ProductReview> searchAdminReviews(String search, ReviewStatus status, Integer rating,
            java.time.Instant from, java.time.Instant to, OffsetPagination pagination);

    long countAdminReviews(String search, ReviewStatus status, Integer rating,
            java.time.Instant from, java.time.Instant to);

    double getAverageRating(String productId);

    Map<Integer, Long> getRatingDistribution(String productId);

    record RatingStats(double averageRating, long reviewCount) {}

    Map<String, RatingStats> getRatingStatsByProductIds(List<String> productIds);

    record MerchantRatingStats(double averageRating, long reviewCount) {}

    MerchantRatingStats getMerchantRatingStats(String merchantId);
}
