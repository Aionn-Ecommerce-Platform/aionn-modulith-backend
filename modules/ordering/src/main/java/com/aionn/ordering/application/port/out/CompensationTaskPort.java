package com.aionn.ordering.application.port.out;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CompensationTaskPort {

    enum Type {
        VOUCHER_RELEASE,
        RESERVATION_RELEASE,
        FLASH_SALE_RELEASE,
        PAYMENT_CANCEL,
        SHIPMENT_CANCEL,
        RETURN_PICKUP_CREATE,
        REFUND,
        STOCK_COMMIT,
        SHIPMENT_REGISTER
    }

    record Task(String taskId, Type type, String resourceId, String userId, String orderId,
            String reason, int attempts, BigDecimal amount, String currency) {

        public Task(String taskId, Type type, String resourceId, String userId, String orderId,
                String reason, int attempts) {
            this(taskId, type, resourceId, userId, orderId, reason, attempts, null, null);
        }
    }

    void enqueue(Task task);

    Optional<Task> findById(String taskId);

    List<String> findRetryableIds(Instant now, int maxAttempts, int limit);

    void markCompleted(String taskId);

    void markFailed(String taskId, String error, Instant nextAttemptAt, boolean deadLetter);

    long countDeadLetters();
}
