package com.aionn.catalog.application.dto.review.query;

import com.aionn.catalog.domain.valueobject.ReviewStatus;
import com.aionn.sharedkernel.application.query.Query;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;

public record GetAdminReviewsQuery(String search, ReviewStatus status, Integer rating,
        OffsetPagination pagination) implements Query {
}
