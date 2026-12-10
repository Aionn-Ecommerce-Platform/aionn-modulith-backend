package com.aionn.ordering.application.port.in.order;

import com.aionn.ordering.application.dto.order.result.OrderPageResult;

/**
 * Platform-wide order listing for system/CS admins. Unlike {@link ListOrdersInputPort}
 * this is not scoped to the caller's user or merchant.
 */
public interface AdminListOrdersInputPort {

    OrderPageResult execute(String status, String merchantId, String search, int page, int limit);
}
