package com.aionn.contracts.port.ordering;

import java.util.Optional;





public interface ReturnLookupPort {

    Optional<ReturnSummary> findReturn(String returnId);

    record ReturnSummary(
            String returnId,
            String orderId,
            String userId,
            String merchantId,
            String status,
            String returnWarehouseId) {
    }
}
