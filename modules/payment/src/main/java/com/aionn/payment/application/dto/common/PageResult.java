package com.aionn.payment.application.dto.common;

import java.util.List;

/** Small paged result used by admin list endpoints. */
public record PageResult<T>(List<T> content, int page, int size, long totalElements) {
}
