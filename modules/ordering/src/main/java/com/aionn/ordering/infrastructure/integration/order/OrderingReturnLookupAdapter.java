package com.aionn.ordering.infrastructure.integration.order;

import com.aionn.contracts.port.ordering.ReturnLookupPort;
import com.aionn.ordering.application.port.out.OrderReturnPersistencePort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class OrderingReturnLookupAdapter implements ReturnLookupPort {

    private final OrderReturnPersistencePort orderReturnPersistencePort;

    @Override
    public Optional<ReturnSummary> findReturn(String returnId) {
        return orderReturnPersistencePort.findById(returnId)
                .map(r -> new ReturnSummary(
                        r.getReturnId(),
                        r.getOrderId(),
                        r.getUserId(),
                        r.getMerchantId(),
                        r.getStatus().name(),
                        r.getReturnWarehouseId()));
    }
}
