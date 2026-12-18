package com.aionn.ordering.application.dto.order.result;

import java.util.List;


public record OrderGroupResult(
        String groupId,
        List<OrderResult> orders) {
}
