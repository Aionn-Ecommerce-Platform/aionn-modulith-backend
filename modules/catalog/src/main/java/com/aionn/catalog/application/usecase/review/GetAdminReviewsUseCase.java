package com.aionn.catalog.application.usecase.review;

import com.aionn.catalog.application.dto.common.PageResult;
import com.aionn.catalog.application.dto.review.query.GetAdminReviewsQuery;
import com.aionn.catalog.application.dto.review.result.ReviewResult;
import com.aionn.catalog.application.mapper.ReviewResultMapper;
import com.aionn.catalog.application.port.in.review.GetAdminReviewsInputPort;
import com.aionn.catalog.application.service.ReviewService;
import com.aionn.catalog.domain.model.ProductReview;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetAdminReviewsUseCase implements GetAdminReviewsInputPort {
    private final ReviewService reviewService;
    private final ReviewResultMapper reviewResultMapper;

    @Override
    @Transactional(readOnly = true)
    public PageResult<ReviewResult> execute(GetAdminReviewsQuery query) {
        PageResult<ProductReview> page = reviewService.getAdminReviews(
                query.search(), query.status(), query.rating(), query.from(), query.to(),
                query.pagination());
        return reviewResultMapper.toPageResult(page);
    }
}
