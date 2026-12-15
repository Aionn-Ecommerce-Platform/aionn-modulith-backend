package com.aionn.ordering.application.service;

import com.aionn.contracts.port.promotion.FlashSaleQueryPort;
import com.aionn.ordering.application.port.out.CompensationTaskPort;
import com.aionn.ordering.application.port.out.OrderPersistencePort;
import com.aionn.ordering.application.port.out.PaymentGateway;
import com.aionn.ordering.application.port.out.ShippingGateway;
import com.aionn.ordering.application.port.out.StockReservationGateway;
import com.aionn.ordering.application.port.out.VoucherGateway;
import com.aionn.ordering.domain.model.Order;
import com.aionn.ordering.domain.model.OrderItem;
import com.aionn.ordering.domain.valueobject.OrderStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Order-owned cancellation workflow. The command tasks are inserted in the
 * same transaction as the order cancellation, then executed immediately after
 * commit. Any command that cannot run is already durable in
 * ordering_compensation_tasks and is retried by CompensationRetryScheduler.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderCancellationOrchestrator {

    private final StockReservationGateway stockReservationGateway;
    private final FlashSaleQueryPort flashSaleQueryPort;
    private final VoucherGateway voucherGateway;
    private final PaymentGateway paymentGateway;
    private final ShippingGateway shippingGateway;
    private final CompensationTaskPort compensationTaskPort;
    private final OrderPersistencePort orderPersistencePort;

    public List<CompensationTaskPort.Task> scheduleCancellation(Order order, String reasonCode,
            String reason, String stockReleaseReason, boolean releaseStock) {
        return scheduleCancellation(order, reasonCode, reason, stockReleaseReason, releaseStock,
                order.getOrderId());
    }

    public List<CompensationTaskPort.Task> scheduleCancellation(Order order, String reasonCode,
            String reason, String stockReleaseReason, boolean releaseStock, String voucherOrderId) {
        List<CompensationTaskPort.Task> tasks = new ArrayList<>();
        String orderId = order.getOrderId();
        if (releaseStock) {
            tasks.add(new CompensationTaskPort.Task(
                    "flash-sale-release:" + orderId,
                    CompensationTaskPort.Type.FLASH_SALE_RELEASE,
                    orderId, null, orderId, stockReleaseReason, 0));
            for (OrderItem item : order.items()) {
                if (item.reservationId() == null) {
                    continue;
                }
                tasks.add(new CompensationTaskPort.Task(
                        "reservation-release:" + item.reservationId(),
                        CompensationTaskPort.Type.RESERVATION_RELEASE,
                        item.reservationId(), null, orderId, stockReleaseReason, 0));
            }
        }
        if (voucherOrderId != null) {
            tasks.add(new CompensationTaskPort.Task(
                    "voucher-release:" + voucherOrderId,
                    CompensationTaskPort.Type.VOUCHER_RELEASE,
                    null, order.getUserId(), voucherOrderId, reason, 0));
        }
        String paymentOrderId = order.getParentOrderId() != null
                ? order.getParentOrderId()
                : orderId;
        // Each sub-order owns its cancellation task so a sibling cancelled later
        // still gets a chance to cancel the shared group payment.
        tasks.add(new CompensationTaskPort.Task(
                "payment-cancel:" + orderId,
                CompensationTaskPort.Type.PAYMENT_CANCEL,
                paymentOrderId, order.getUserId(), orderId, reason, 0));
        tasks.add(new CompensationTaskPort.Task(
                "shipment-cancel:" + orderId,
                CompensationTaskPort.Type.SHIPMENT_CANCEL,
                orderId, null, orderId, reason, 0));
        for (CompensationTaskPort.Task task : tasks) {
            compensationTaskPort.enqueue(task);
        }
        return tasks;
    }

    public List<CompensationTaskPort.Task> scheduleVoucherRelease(String userId,
            String voucherOrderId, String reason) {
        CompensationTaskPort.Task task = new CompensationTaskPort.Task(
                "voucher-release:" + voucherOrderId,
                CompensationTaskPort.Type.VOUCHER_RELEASE,
                null, userId, voucherOrderId, reason, 0);
        compensationTaskPort.enqueue(task);
        return List.of(task);
    }

    public void executeScheduledCancellation(List<CompensationTaskPort.Task> scheduledTasks) {
        if (scheduledTasks == null) {
            return;
        }
        for (CompensationTaskPort.Task scheduled : scheduledTasks) {
            try {
                CompensationTaskPort.Task task = compensationTaskPort.findById(scheduled.taskId())
                        .orElse(null);
                if (task == null) {
                    continue;
                }
                execute(task);
                compensationTaskPort.markCompleted(task.taskId());
            } catch (RuntimeException ex) {
                log.error("Cancellation task {} failed; left pending for retry",
                        scheduled.taskId(), ex);
            }
        }
    }

    private void execute(CompensationTaskPort.Task task) {
        switch (task.type()) {
            case FLASH_SALE_RELEASE -> flashSaleQueryPort.release(task.resourceId());
            case RESERVATION_RELEASE -> stockReservationGateway.release(task.resourceId(), task.reason());
            case VOUCHER_RELEASE -> voucherGateway.release(task.userId(), task.orderId(), task.reason());
            case PAYMENT_CANCEL -> {
                if (!groupPaymentStillNeeded(task)) {
                    paymentGateway.cancelPendingForOrder(
                            task.resourceId(), "ORDER_CANCELLED", task.reason());
                }
            }
            case SHIPMENT_CANCEL -> shippingGateway.cancelOpenShipments(task.orderId(), task.reason());
            default -> throw new IllegalStateException(
                    "Unsupported cancellation task type: " + task.type());
        }
    }

    private boolean groupPaymentStillNeeded(CompensationTaskPort.Task task) {
        if (task.orderId() == null || task.resourceId() == null
                || task.orderId().equals(task.resourceId())) {
            return false;
        }
        List<Order> group = orderPersistencePort.findByParentOrderId(task.resourceId());
        if (group == null || group.isEmpty()) {
            return false;
        }
        return group.stream().anyMatch(order -> order.getStatus() != OrderStatus.CANCELLED
                && order.getStatus() != OrderStatus.REJECTED);
    }
}
