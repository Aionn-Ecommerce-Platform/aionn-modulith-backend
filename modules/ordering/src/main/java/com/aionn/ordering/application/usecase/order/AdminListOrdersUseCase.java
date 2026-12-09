package com.aionn.ordering.application.usecase.order;

import com.aionn.ordering.application.dto.order.result.OrderPageResult;
import com.aionn.ordering.application.mapper.OrderResultMapper;
import com.aionn.ordering.application.port.in.order.AdminListOrdersInputPort;
import com.aionn.ordering.application.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminListOrdersUseCase implements AdminListOrdersInputPort {

    private final OrderService orderService;
    private final OrderResultMapper orderResultMapper;

    @Override
    @Transactional(readOnly = true)
    public OrderPageResult execute(String status, String merchantId, String search, int page, int limit) {
        OrderService.OrderPage result = orderService.searchAdminPage(status, merchantId, search, page, limit);
        return new OrderPageResult(orderResultMapper.toResults(result.content()), result.totalElements());
    }
}
