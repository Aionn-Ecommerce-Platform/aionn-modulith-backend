package com.aionn.ordering.application.port.in.order;

import com.aionn.ordering.application.dto.order.result.OrderPageResult;





public interface AdminListOrdersInputPort {

    OrderPageResult execute(String status, String merchantId, String search, int page, int limit);
}
