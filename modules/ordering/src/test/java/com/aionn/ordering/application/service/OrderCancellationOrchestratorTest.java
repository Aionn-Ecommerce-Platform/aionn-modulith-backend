package com.aionn.ordering.application.service;

import com.aionn.contracts.port.promotion.FlashSaleQueryPort;
import com.aionn.ordering.application.port.out.CompensationTaskPort;
import com.aionn.ordering.application.port.out.CompensationTaskPort.DeadLetterTask;
import com.aionn.ordering.application.port.out.OrderPersistencePort;
import com.aionn.ordering.application.port.out.PaymentGateway;
import com.aionn.ordering.application.port.out.ShippingGateway;
import com.aionn.ordering.application.port.out.StockReservationGateway;
import com.aionn.ordering.application.port.out.VoucherGateway;
import com.aionn.ordering.domain.model.Order;
import com.aionn.ordering.domain.model.OrderItem;
import com.aionn.ordering.domain.valueobject.OrderStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderCancellationOrchestratorTest {

    @Mock
    private StockReservationGateway stockReservationGateway;
    @Mock
    private FlashSaleQueryPort flashSaleQueryPort;
    @Mock
    private VoucherGateway voucherGateway;
    @Mock
    private PaymentGateway paymentGateway;
    @Mock
    private ShippingGateway shippingGateway;
    @Mock
    private OrderPersistencePort orderPersistencePort;

    private final FakeTaskPort taskPort = new FakeTaskPort();

    private OrderCancellationOrchestrator orchestrator() {
        return new OrderCancellationOrchestrator(
                stockReservationGateway, flashSaleQueryPort, voucherGateway,
                paymentGateway, shippingGateway, taskPort, orderPersistencePort);
    }

    @Test
    void schedulesDurableTasksAndExecutesEveryParticipantCommand() {
        Order order = mock(Order.class);
        OrderItem item = mock(OrderItem.class);
        when(order.getOrderId()).thenReturn("order-1");
        when(order.getUserId()).thenReturn("user-1");
        when(order.items()).thenReturn(List.of(item));
        when(item.reservationId()).thenReturn("res-1");

        List<CompensationTaskPort.Task> tasks = orchestrator().scheduleCancellation(
                order, "PAYMENT_TIMEOUT", "Payment timeout", "auto-cancel", true);

        assertThat(tasks).extracting(CompensationTaskPort.Task::type).containsExactly(
                CompensationTaskPort.Type.FLASH_SALE_RELEASE,
                CompensationTaskPort.Type.RESERVATION_RELEASE,
                CompensationTaskPort.Type.VOUCHER_RELEASE,
                CompensationTaskPort.Type.PAYMENT_CANCEL,
                CompensationTaskPort.Type.SHIPMENT_CANCEL);
        assertThat(taskPort.enqueued).hasSize(5);

        orchestrator().executeScheduledCancellation(tasks);

        verify(flashSaleQueryPort).release("order-1");
        verify(stockReservationGateway).release("res-1", "auto-cancel");
        verify(voucherGateway).release("user-1", "order-1", "Payment timeout");
        verify(paymentGateway).cancelPendingForOrder(
                "order-1", "ORDER_CANCELLED", "Payment timeout");
        verify(shippingGateway).cancelOpenShipments("order-1", "Payment timeout");
        assertThat(taskPort.completed).containsExactlyInAnyOrder(
                "flash-sale-release:order-1",
                "reservation-release:res-1",
                "voucher-release:order-1",
                "payment-cancel:order-1",
                "shipment-cancel:order-1");
    }

    @Test
    void usesParentOrderIdForGroupPaymentButChildOrderIdForVoucherByDefault() {
        Order order = mock(Order.class);
        when(order.getOrderId()).thenReturn("order-child");
        when(order.getParentOrderId()).thenReturn("group-1");
        when(order.getUserId()).thenReturn("user-1");
        when(order.items()).thenReturn(List.of());

        List<CompensationTaskPort.Task> tasks = orchestrator().scheduleCancellation(
                order, "USER_CANCELLED", "Changed mind", "order-cancelled", true);
        orchestrator().executeScheduledCancellation(tasks);

        verify(flashSaleQueryPort).release("order-child");
        verify(voucherGateway).release("user-1", "order-child", "Changed mind");
        verify(paymentGateway).cancelPendingForOrder(
                "group-1", "ORDER_CANCELLED", "Changed mind");
        verify(shippingGateway).cancelOpenShipments("order-child", "Changed mind");
    }

    @Test
    void keepsGroupPaymentPendingWhileASiblingOrderCanStillBePaid() {
        Order order = mock(Order.class);
        Order sibling = mock(Order.class);
        when(order.getOrderId()).thenReturn("order-child");
        when(order.getParentOrderId()).thenReturn("group-1");
        when(order.getUserId()).thenReturn("user-1");
        when(order.items()).thenReturn(List.of());
        when(sibling.getStatus()).thenReturn(OrderStatus.PENDING);
        when(orderPersistencePort.findByParentOrderId("group-1")).thenReturn(List.of(sibling));

        List<CompensationTaskPort.Task> tasks = orchestrator().scheduleCancellation(
                order, "USER_CANCELLED", "Changed mind", "order-cancelled", true);
        orchestrator().executeScheduledCancellation(tasks);

        verify(paymentGateway, never()).cancelPendingForOrder(anyString(), anyString(), anyString());
        assertThat(taskPort.completed).contains("payment-cancel:order-child");
    }

    @Test
    void cancelsGroupPaymentOnceEverySiblingIsTerminal() {
        Order order = mock(Order.class);
        Order cancelledSibling = mock(Order.class);
        when(order.getOrderId()).thenReturn("order-child");
        when(order.getParentOrderId()).thenReturn("group-1");
        when(order.getUserId()).thenReturn("user-1");
        when(order.items()).thenReturn(List.of());
        when(cancelledSibling.getStatus()).thenReturn(OrderStatus.CANCELLED);
        when(orderPersistencePort.findByParentOrderId("group-1"))
                .thenReturn(List.of(cancelledSibling));

        List<CompensationTaskPort.Task> tasks = orchestrator().scheduleCancellation(
                order, "USER_CANCELLED", "Changed mind", "order-cancelled", true);
        orchestrator().executeScheduledCancellation(tasks);

        verify(paymentGateway).cancelPendingForOrder(
                "group-1", "ORDER_CANCELLED", "Changed mind");
    }

    @Test
    void schedulesExplicitGroupVoucherReleaseTask() {
        List<CompensationTaskPort.Task> tasks = orchestrator().scheduleVoucherRelease(
                "user-1", "group-1", "PAYMENT_FAILED");
        orchestrator().executeScheduledCancellation(tasks);

        verify(voucherGateway).release("user-1", "group-1", "PAYMENT_FAILED");
        assertThat(taskPort.completed).contains("voucher-release:group-1");
    }

    @Test
    void skipsStockTasksForCarrierReturnButSchedulesOtherParticipants() {
        Order order = mock(Order.class);
        when(order.getOrderId()).thenReturn("order-1");
        when(order.getUserId()).thenReturn("user-1");

        List<CompensationTaskPort.Task> tasks = orchestrator().scheduleCancellation(
                order, "RETURNED_TO_SENDER", "Carrier returned shipment", null, false);
        orchestrator().executeScheduledCancellation(tasks);

        assertThat(tasks).extracting(CompensationTaskPort.Task::type).containsExactly(
                CompensationTaskPort.Type.VOUCHER_RELEASE,
                CompensationTaskPort.Type.PAYMENT_CANCEL,
                CompensationTaskPort.Type.SHIPMENT_CANCEL);
        verifyNoInteractions(stockReservationGateway, flashSaleQueryPort);
        verify(voucherGateway).release("user-1", "order-1", "Carrier returned shipment");
        verify(paymentGateway).cancelPendingForOrder(
                "order-1", "ORDER_CANCELLED", "Carrier returned shipment");
        verify(shippingGateway).cancelOpenShipments("order-1", "Carrier returned shipment");
    }

    @Test
    void leavesFailedTaskPendingSoCompensationSchedulerCanRetryIt() {
        Order order = mock(Order.class);
        OrderItem item = mock(OrderItem.class);
        when(order.getOrderId()).thenReturn("order-1");
        when(order.getUserId()).thenReturn("user-1");
        when(order.items()).thenReturn(List.of(item));
        when(item.reservationId()).thenReturn("res-1");
        doThrow(new RuntimeException("inventory down"))
                .when(stockReservationGateway).release("res-1", "auto-cancel");

        List<CompensationTaskPort.Task> tasks = orchestrator().scheduleCancellation(
                order, "PAYMENT_TIMEOUT", "Payment timeout", "auto-cancel", true);
        orchestrator().executeScheduledCancellation(tasks);

        assertThat(taskPort.completed).doesNotContain("reservation-release:res-1");
        assertThat(taskPort.active).containsKey("reservation-release:res-1");
        assertThat(taskPort.completed).contains("payment-cancel:order-1",
                "shipment-cancel:order-1");
    }

    @Test
    void skipsTasksAlreadyCompletedByEarlierOrchestration() {
        Order order = mock(Order.class);
        when(order.getOrderId()).thenReturn("order-1");
        when(order.getUserId()).thenReturn("user-1");
        when(order.items()).thenReturn(List.of());

        List<CompensationTaskPort.Task> tasks = orchestrator().scheduleCancellation(
                order, "USER_CANCELLED", "Changed mind", "order-cancelled", true);
        orchestrator().executeScheduledCancellation(tasks);
        orchestrator().executeScheduledCancellation(tasks);

        verify(paymentGateway).cancelPendingForOrder(
                "order-1", "ORDER_CANCELLED", "Changed mind");
        verify(shippingGateway).cancelOpenShipments("order-1", "Changed mind");
    }

    @Test
    void propagatesEnqueueFailureSoCancellationTransactionRollsBack() {
        Order order = mock(Order.class);
        when(order.getOrderId()).thenReturn("order-1");
        when(order.getUserId()).thenReturn("user-1");
        when(order.items()).thenReturn(List.of());
        taskPort.failOnEnqueue = true;

        assertThatThrownBy(() -> orchestrator().scheduleCancellation(
                order, "USER_CANCELLED", "Changed mind", "order-cancelled", true))
                .isInstanceOf(RuntimeException.class);

        verifyNoInteractions(paymentGateway, shippingGateway, voucherGateway);
    }

    private static final class FakeTaskPort implements CompensationTaskPort {
        private final List<Task> enqueued = new ArrayList<>();
        private final Map<String, Task> active = new LinkedHashMap<>();
        private final List<String> completed = new ArrayList<>();
        private boolean failOnEnqueue;

        @Override
        public void enqueue(Task task) {
            if (failOnEnqueue) {
                throw new IllegalStateException("task storage down");
            }
            enqueued.add(task);
            active.putIfAbsent(task.taskId(), task);
        }

        @Override
        public Optional<Task> findById(String taskId) {
            return Optional.ofNullable(active.get(taskId));
        }

        @Override
        public List<String> findRetryableIds(Instant now, int maxAttempts, int limit) {
            return List.of();
        }

        @Override
        public List<DeadLetterTask> findDeadLetters(int limit, int offset) {
            return List.of();
        }

        @Override
        public boolean requeueDeadLetter(String taskId) {
            return false;
        }

        @Override
        public void markCompleted(String taskId) {
            active.remove(taskId);
            completed.add(taskId);
        }

        @Override
        public void markFailed(String taskId, String error, Instant nextAttemptAt,
                boolean deadLetter) {
        }

        @Override
        public long countDeadLetters() {
            return 0;
        }
    }
}
