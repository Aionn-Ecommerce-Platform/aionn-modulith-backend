package com.aionn.ordering.application.dto.order.result;

import java.util.List;

/** Result of a multi-merchant checkout: one sub-order per merchant, one group id. */
public record OrderGroupResult(
        String groupId,
        List<OrderResult> orders) {
}
