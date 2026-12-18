package com.aionn.ordering.adapter.rest.dto.response;

import java.util.List;


public record OrderGroupResponse(
        String groupId,
        List<OrderResponse> orders) {
}
