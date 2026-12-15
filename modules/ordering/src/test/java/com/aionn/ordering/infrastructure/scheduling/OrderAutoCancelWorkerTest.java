package com.aionn.ordering.infrastructure.scheduling;

import com.aionn.ordering.application.port.out.CompensationTaskPort;
import com.aionn.ordering.application.port.out.OrderPersistencePort;
import com.aionn.ordering.application.port.out.integration.OrderingIntegrationEventPublisherPort;
import com.aionn.ordering.application.port.out.integration.OrderingIntegrationEventPublisherPort.CancellationKind;
import com.aionn.ordering.application.service.OrderCancellationOrchestrator;
import com.aionn.ordering.domain.exception.OrderingException;
import com.aionn.ordering.domain.model.Order;
import com.aionn.ordering.domain.valueobject.OrderStatus;
import com.aionn.sharedkernel.application.port.EventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderAutoCancelWorkerTest {

    @Mock
    private OrderPersistencePort orderPersistencePort;

    @Mock
    private EventPublisher eventPublisher;

    @Mock
    private OrderingIntegrationEventPublisherPort integrationEventPublisher;

    @Mock
    private OrderCancellationOrchestrator cancellationOrchestrator;

    @Mock
    private TransactionTemplate transactionTemplate;

    @Mock
    private Clock clock;

    @InjectMocks
    private OrderAutoCancelWorker worker;

    @BeforeEach
    void setUp() {
        lenient().when(transactionTemplate.execute(any())).thenAnswer(invocation ->
                ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null));
    }

    @Test
    void cancelsOrderAndSchedulesDurableCompensationTasks() {
        String orderId = "order-1";
        Instant now = Instant.parse("2026-01-01T12:00:00Z");
        Order order = mock(Order.class);
        Order savedOrder = mock(Order.class);

        when(orderPersistencePort.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(order.getStatus()).thenReturn(OrderStatus.PENDING);
        when(clock.instant()).thenReturn(now);
        when(order.pullEvents()).thenReturn(List.of());
        when(orderPersistencePort.save(order)).thenReturn(savedOrder);
        when(savedOrder.getOrderId()).thenReturn(orderId);
        CompensationTaskPort.Task cancellationTask = new CompensationTaskPort.Task(
                "payment-cancel:" + orderId, CompensationTaskPort.Type.PAYMENT_CANCEL,
                orderId, null, orderId, "Payment timeout", 0);
        when(cancellationOrchestrator.scheduleCancellation(
                savedOrder, "PAYMENT_TIMEOUT", "Payment timeout", "auto-cancel", true))
                .thenReturn(List.of(cancellationTask));

        worker.cancelOneExpired(orderId);

        verify(order).autoCancel("PAYMENT_TIMEOUT", now);
        verify(orderPersistencePort).save(order);
        verify(eventPublisher).publish(anyList());
        verify(integrationEventPublisher).publishOrderCancelled(
                eq(orderId), eq("PAYMENT_TIMEOUT"), eq("Payment timeout"),
                eq(CancellationKind.AUTO_CANCELLED));
        verify(cancellationOrchestrator).scheduleCancellation(
                savedOrder, "PAYMENT_TIMEOUT", "Payment timeout", "auto-cancel", true);
        verify(cancellationOrchestrator).executeScheduledCancellation(List.of(cancellationTask));
    }

    @Test
    void throwsExceptionWhenOrderNotFound() {
        String orderId = "non-existent";

        when(orderPersistencePort.findByIdForUpdate(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> worker.cancelOneExpired(orderId))
                .isInstanceOf(OrderingException.class);

        verify(orderPersistencePort, never()).save(any());
        verifyNoInteractions(cancellationOrchestrator);
    }

    @Test
    void skipsAnOrderThatIsNoLongerPending() {
        String orderId = "order-2";
        Order order = mock(Order.class);
        when(orderPersistencePort.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(order.getStatus()).thenReturn(OrderStatus.SHIPPED);

        worker.cancelOneExpired(orderId);

        verify(order, never()).autoCancel(anyString(), any());
        verify(orderPersistencePort, never()).save(any(Order.class));
        verifyNoInteractions(integrationEventPublisher);
        verify(cancellationOrchestrator).executeScheduledCancellation(List.of());
    }
}
