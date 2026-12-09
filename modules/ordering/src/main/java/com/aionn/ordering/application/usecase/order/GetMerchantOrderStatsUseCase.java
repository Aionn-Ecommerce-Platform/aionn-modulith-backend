package com.aionn.ordering.application.usecase.order;

import com.aionn.ordering.application.port.in.order.GetMerchantOrderStatsQueryPort;
import com.aionn.ordering.application.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class GetMerchantOrderStatsUseCase implements GetMerchantOrderStatsQueryPort {

    private final OrderService orderService;

    @Override
    @Transactional(readOnly = true)
    public Map<String, Long> execute(String ownerId) {
        return orderService.countMerchantOrdersByStatus(ownerId);
    }
}
