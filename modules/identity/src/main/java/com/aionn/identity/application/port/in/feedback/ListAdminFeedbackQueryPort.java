package com.aionn.identity.application.port.in.feedback;

import com.aionn.identity.application.dto.common.PageResult;
import com.aionn.identity.application.dto.feedback.result.FeedbackResult;
import com.aionn.identity.domain.valueobject.FeedbackCategory;
import com.aionn.identity.domain.valueobject.FeedbackStatus;

public interface ListAdminFeedbackQueryPort {

    PageResult<FeedbackResult> execute(FeedbackStatus status, FeedbackCategory category, String search,
            java.time.Instant from, java.time.Instant to, int page, int size);

    default PageResult<FeedbackResult> execute(FeedbackStatus status, FeedbackCategory category, String search,
            int page, int size) {
        return execute(status, category, search, null, null, page, size);
    }
}
