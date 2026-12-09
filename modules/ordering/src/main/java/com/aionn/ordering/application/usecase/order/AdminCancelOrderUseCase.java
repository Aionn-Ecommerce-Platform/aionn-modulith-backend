package com.aionn.ordering.application.usecase.order;

import com.aionn.ordering.application.dto.order.command.AdminCancelOrderCommand;
import com.aionn.ordering.application.dto.order.result.OrderResult;
import com.aionn.ordering.application.mapper.OrderResultMapper;
import com.aionn.ordering.application.port.in.order.AdminCancelOrderInputPort;
import com.aionn.ordering.application.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AdminCancelOrderUseCase implements AdminCancelOrderInputPort {

    private final OrderService orderService;
    private final OrderResultMapper orderResultMapper;

    @Override
    public OrderResult execute(AdminCancelOrderCommand command) {
        return orderResultMapper.toResult(orderService.adminCancel(command));
    }
}
