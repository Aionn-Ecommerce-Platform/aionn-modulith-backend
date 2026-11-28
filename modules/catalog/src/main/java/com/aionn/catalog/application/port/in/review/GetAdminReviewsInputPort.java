package com.aionn.catalog.application.port.in.review;

import com.aionn.catalog.application.dto.common.PageResult;
import com.aionn.catalog.application.dto.review.query.GetAdminReviewsQuery;
import com.aionn.catalog.application.dto.review.result.ReviewResult;

public interface GetAdminReviewsInputPort {
    PageResult<ReviewResult> execute(GetAdminReviewsQuery query);
}
