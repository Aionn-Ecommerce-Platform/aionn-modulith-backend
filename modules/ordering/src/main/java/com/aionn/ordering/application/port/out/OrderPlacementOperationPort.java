package com.aionn.ordering.application.port.out;

public interface OrderPlacementOperationPort {

    record Operation(String orderId, String requestHash, boolean completed, boolean claimed) {}

    Operation start(String userId, String idempotencyKey, String requestHash, String proposedOrderId);

    void complete(String userId, String idempotencyKey, String orderId);

    // Releases a claimed placement that failed before an order was persisted so the
    // client can retry with the same idempotency key (including corrected vouchers).
    void release(String userId, String idempotencyKey, String orderId);
}
