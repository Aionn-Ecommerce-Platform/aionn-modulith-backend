package com.aionn.ordering.application.port.in.order;

import com.aionn.ordering.application.dto.order.command.PlaceOrderCommand;
import com.aionn.ordering.application.dto.order.result.OrderGroupResult;

public interface PlaceOrderGroupInputPort {
    OrderGroupResult execute(PlaceOrderCommand command);
}
