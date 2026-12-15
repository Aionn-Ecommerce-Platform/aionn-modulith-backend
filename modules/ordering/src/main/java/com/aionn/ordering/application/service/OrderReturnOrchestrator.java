package com.aionn.ordering.application.service;

import com.aionn.ordering.application.port.out.CompensationTaskPort;
import com.aionn.ordering.application.port.out.ShippingGateway;
import com.aionn.ordering.domain.model.OrderReturn;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Order-owned return fulfillment workflow. The pickup command is persisted in
 * the same transaction as the return approval and dispatched after commit.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderReturnOrchestrator {

    private final CompensationTaskPort compensationTaskPort;
    private final ShippingGateway shippingGateway;

    public static String pickupTaskId(String returnId) {
        return "return-pickup:" + returnId;
    }

    public void scheduleReturnPickup(OrderReturn orderReturn) {
        compensationTaskPort.enqueue(new CompensationTaskPort.Task(
                pickupTaskId(orderReturn.getReturnId()),
                CompensationTaskPort.Type.RETURN_PICKUP_CREATE,
                orderReturn.getReturnId(), orderReturn.getUserId(), orderReturn.getOrderId(),
                "return-approved", 0));
    }

    public void executeReturnPickup(String returnId) {
        String taskId = pickupTaskId(returnId);
        try {
            CompensationTaskPort.Task task = compensationTaskPort.findById(taskId).orElse(null);
            if (task == null) {
                return;
            }
            shippingGateway.createReturnPickup(task.resourceId());
            compensationTaskPort.markCompleted(task.taskId());
        } catch (RuntimeException ex) {
            log.error("Return pickup task {} failed; left pending for retry", taskId, ex);
        }
    }
}
