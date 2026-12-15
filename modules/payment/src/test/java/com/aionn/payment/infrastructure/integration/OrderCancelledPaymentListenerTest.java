package com.aionn.payment.infrastructure.integration;

import com.aionn.contracts.event.ordering.OrderCancelledIntegrationEvent;
import com.aionn.payment.application.service.PaymentService;
import com.aionn.payment.infrastructure.integration.listener.OrderCancelledPaymentListener;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class OrderCancelledPaymentListenerTest {

    @Mock
    private PaymentService paymentService;

    private OrderCancelledPaymentListener listener;

    @BeforeEach
    void setUp() {
        listener = new OrderCancelledPaymentListener(paymentService);
    }

    @Test
    void shouldCancelPendingPaymentsForCancelledOrder() {
        OrderCancelledIntegrationEvent event = new OrderCancelledIntegrationEvent(
                "evt-1", "order-1", "PAYMENT_TIMEOUT", "Payment timeout",
                OrderCancelledIntegrationEvent.CancellationType.AUTO_CANCELLED, Instant.now());

        assertDoesNotThrow(() -> listener.on(event));

        verify(paymentService).cancelPendingForOrder("order-1", "PAYMENT_TIMEOUT", "Payment timeout");
    }

    @Test
    void shouldRethrowFailureForOutboxRetry() {
        OrderCancelledIntegrationEvent event = new OrderCancelledIntegrationEvent(
                "evt-2", "order-2", "USER_CANCELLED", "Changed mind",
                OrderCancelledIntegrationEvent.CancellationType.USER_CANCELLED, Instant.now());
        doThrow(new RuntimeException("gateway down"))
                .when(paymentService).cancelPendingForOrder("order-2", "USER_CANCELLED", "Changed mind");

        assertThrows(RuntimeException.class, () -> listener.on(event));
    }
}
