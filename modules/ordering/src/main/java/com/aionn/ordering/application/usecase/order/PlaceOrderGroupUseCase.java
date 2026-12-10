package com.aionn.ordering.application.usecase.order;

import com.aionn.ordering.application.dto.order.command.PlaceOrderCommand;
import com.aionn.ordering.application.dto.order.result.OrderGroupResult;
import com.aionn.ordering.application.mapper.OrderResultMapper;
import com.aionn.ordering.application.port.in.order.PlaceOrderGroupInputPort;
import com.aionn.ordering.application.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PlaceOrderGroupUseCase implements PlaceOrderGroupInputPort {

    private final OrderService orderService;
    private final OrderResultMapper orderResultMapper;

    @Override
    @Transactional
    public OrderGroupResult execute(PlaceOrderCommand command) {
        OrderService.GroupPlacement placement = orderService.placeGroupOrder(command);
        return new OrderGroupResult(placement.groupId(),
                orderResultMapper.toResults(placement.orders()));
    }
}
