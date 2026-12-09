package com.aionn.ordering.application.port.in.order;

import com.aionn.ordering.application.dto.order.command.AdminCancelOrderCommand;
import com.aionn.ordering.application.dto.order.result.OrderResult;

public interface AdminCancelOrderInputPort {

    OrderResult execute(AdminCancelOrderCommand command);
}
