package com.aionn.ordering.adapter.rest.dto.response;

import java.util.List;

/** API shape for a multi-merchant checkout group. */
public record OrderGroupResponse(
        String groupId,
        List<OrderResponse> orders) {
}
