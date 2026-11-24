package com.aionn.contracts.port.ordering;

import java.util.Optional;

/**
 * Read-only lookup used by shipping to book a reverse pickup for an approved
 * return without owning the return aggregate.
 */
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
