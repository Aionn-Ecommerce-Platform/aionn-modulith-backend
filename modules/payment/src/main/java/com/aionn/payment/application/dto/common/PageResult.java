package com.aionn.payment.application.dto.common;

import java.util.List;


public record PageResult<T>(List<T> content, int page, int size, long totalElements) {
}
