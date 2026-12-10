package com.aionn.catalog.infrastructure.persistence.adapter.review;

import java.util.Locale;
import java.time.Instant;

import com.aionn.catalog.application.port.out.review.ProductReviewPersistencePort;
import com.aionn.catalog.domain.model.ProductReview;
import com.aionn.catalog.domain.exception.CatalogErrorCode;
import com.aionn.catalog.domain.exception.CatalogException;
import com.aionn.catalog.domain.valueobject.ReviewStatus;
import com.aionn.catalog.infrastructure.persistence.entity.ProductReviewEntity;
import com.aionn.catalog.infrastructure.persistence.mapper.ReviewDomainMapper;
import com.aionn.catalog.infrastructure.persistence.repository.review.ProductReviewRepository;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import lombok.RequiredArgsConstructor;
import org.springframework.data.core.TypedPropertyPath;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class ProductReviewPersistenceAdapter implements ProductReviewPersistencePort {

    private final ProductReviewRepository jpa;
    private final ReviewDomainMapper mapper;

    private static final Instant MIN_DATE = Instant.EPOCH;
    private static final Instant MAX_DATE = Instant.parse("9999-12-31T23:59:59Z");

    private static String toSearchPattern(String search) {
        return search == null || search.isBlank()
                ? null
                : "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
    }

    @Override
    public ProductReview save(ProductReview review) {
        try {
            return mapper.toDomain(jpa.save(mapper.toEntity(review)));
        } catch (DataIntegrityViolationException ex) {
            if (isDuplicateReviewViolation(ex)) {
                throw new CatalogException(CatalogErrorCode.REVIEW_ALREADY_EXISTS);
            }
            throw ex;
        }
    }

    @Override
    public Optional<ProductReview> findById(String reviewId) {
        return jpa.findById(reviewId).map(mapper::toDomain);
    }

    /**
     * Legacy reviews created before item-level reviews can have a NULL sku_id.
     * They are intentionally not backfilled and do not consume item-level review
     * eligibility: only a review matching the same order and SKU blocks a duplicate.
     */
    @Override
    public boolean existsByUserIdAndOrderIdAndSkuId(String userId, String orderId, String skuId) {
        return jpa.existsByUserIdAndOrderIdAndSkuId(userId, orderId, skuId);
    }

    @Override
    public boolean existsByUserIdAndProductId(String userId, String productId) {
        return jpa.existsByUserIdAndProductId(userId, productId);
    }

    @Override
    public List<ProductReview> findByProductIdAndStatus(String productId, ReviewStatus status,
            OffsetPagination pagination) {
        return jpa.findByProductIdAndStatus(productId, status.name(),
                PageRequest.of(pagination.page(), pagination.size(),
                        Sort.by(Sort.Direction.DESC, TypedPropertyPath.path(ProductReviewEntity::getCreatedAt))
                                .and(Sort.by(Sort.Direction.ASC, TypedPropertyPath.path(ProductReviewEntity::getReviewId)))))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByProductIdAndStatus(String productId, ReviewStatus status) {
        return jpa.countByProductIdAndStatus(productId, status.name());
    }

    @Override
    public List<ProductReview> findByProductId(String productId, OffsetPagination pagination) {
        return jpa.findByProductId(productId,
                PageRequest.of(pagination.page(), pagination.size(),
                        Sort.by(Sort.Direction.DESC, TypedPropertyPath.path(ProductReviewEntity::getCreatedAt))
                                .and(Sort.by(Sort.Direction.ASC,
                                        TypedPropertyPath.path(ProductReviewEntity::getReviewId)))))
                .stream().map(mapper::toDomain).toList();
    }

    @Override
    public long countByProductId(String productId) {
        return jpa.countByProductId(productId);
    }

    @Override
    public List<ProductReview> findByUserId(String userId, OffsetPagination pagination) {
        return jpa.findByUserId(userId,
                PageRequest.of(pagination.page(), pagination.size(),
                        Sort.by(Sort.Direction.DESC, TypedPropertyPath.path(ProductReviewEntity::getCreatedAt))
                                .and(Sort.by(Sort.Direction.ASC, TypedPropertyPath.path(ProductReviewEntity::getReviewId)))))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByUserId(String userId) {
        return jpa.countByUserId(userId);
    }

    @Override
    public List<ProductReview> findByMerchantId(String merchantId, Boolean replied, String search,
            OffsetPagination pagination) {
        return jpa.findByMerchantId(merchantId, replied, search,
                PageRequest.of(pagination.page(), pagination.size(),
                        Sort.by(Sort.Direction.DESC, TypedPropertyPath.path(ProductReviewEntity::getCreatedAt))
                                .and(Sort.by(Sort.Direction.ASC,
                                        TypedPropertyPath.path(ProductReviewEntity::getReviewId)))))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByMerchantId(String merchantId, Boolean replied, String search) {
        return jpa.countByMerchantId(merchantId, replied, search);
    }

    @Override
    public List<ProductReview> findByStatus(ReviewStatus status, OffsetPagination pagination) {
        return jpa.findByStatus(status.name(),
                PageRequest.of(pagination.page(), pagination.size(),
                        Sort.by(Sort.Direction.DESC, TypedPropertyPath.path(ProductReviewEntity::getReportedAt))
                                .and(Sort.by(Sort.Direction.ASC, TypedPropertyPath.path(ProductReviewEntity::getReviewId)))))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByStatus(ReviewStatus status) {
        return jpa.countByStatus(status.name());
    }

    @Override
    public List<ProductReview> searchAdminReviews(String search, ReviewStatus status, Integer rating,
            java.time.Instant from, java.time.Instant to, OffsetPagination pagination) {
        return jpa.searchAdminReviews(
                status == null ? null : status.name(),
                rating == null ? 0 : rating,
                from != null ? from : MIN_DATE,
                to != null ? to : MAX_DATE,
                toSearchPattern(search),
                PageRequest.of(pagination.page(), pagination.size(),
                        Sort.by(Sort.Direction.DESC, TypedPropertyPath.path(ProductReviewEntity::getCreatedAt))
                                .and(Sort.by(Sort.Direction.ASC,
                                        TypedPropertyPath.path(ProductReviewEntity::getReviewId)))))
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countAdminReviews(String search, ReviewStatus status, Integer rating,
            java.time.Instant from, java.time.Instant to) {
        return jpa.countAdminReviews(
                status == null ? null : status.name(),
                rating == null ? 0 : rating,
                from != null ? from : MIN_DATE,
                to != null ? to : MAX_DATE,
                toSearchPattern(search));
    }

    @Override
    public double getAverageRating(String productId) {
        return jpa.getAverageRating(productId);
    }

    @Override
    public Map<Integer, Long> getRatingDistribution(String productId) {
        Map<Integer, Long> distribution = new HashMap<>();
        for (int i = 1; i <= 5; i++) {
            distribution.put(i, 0L);
        }
        for (Object[] row : jpa.countRatingsGroupByRating(productId)) {
            int rating = ((Number) row[0]).intValue();
            long count = ((Number) row[1]).longValue();
            distribution.put(rating, count);
        }
        return distribution;
    }

        @Override
    public Map<String, RatingStats> getRatingStatsByProductIds(List<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        List<Object[]> rows = jpa.getRatingStatsByProductIds(productIds);
        Map<String, RatingStats> stats = new HashMap<>();
        for (Object[] row : rows) {
            String productId = (String) row[0];
            double avg = ((Number) row[1]).doubleValue();
            long count = ((Number) row[2]).longValue();
            stats.put(productId, new RatingStats(avg, count));
        }
        return stats;
    }

    @Override
    public MerchantRatingStats getMerchantRatingStats(String merchantId) {
        List<Object[]> rows = jpa.getMerchantRatingStats(merchantId);
        if (rows == null || rows.isEmpty()) {
            return new MerchantRatingStats(0.0, 0L);
        }
        Object[] row = rows.get(0);
        if (row.length < 2) {
            return new MerchantRatingStats(0.0, 0L);
        }
        return new MerchantRatingStats(((Number) row[0]).doubleValue(), ((Number) row[1]).longValue());
    }

    private static boolean isDuplicateReviewViolation(DataIntegrityViolationException exception) {
        Throwable current = exception;
        while (current != null) {
            String message = current.getMessage();
            if (message != null) {
                String normalized = message.toLowerCase(Locale.ROOT);
                if (normalized.contains("uq_reviews_user_order_sku")
                        || (normalized.contains("user_id") && normalized.contains("order_id")
                                && normalized.contains("sku_id"))) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }
}
