package com.aionn.ordering.infrastructure.observability;

import com.aionn.ordering.application.port.out.observability.OrderingMetricsPort;
import com.aionn.ordering.domain.event.OrderEvents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class OrderingMetricsEventListenerTest {

    @Mock
    private OrderingMetricsPort metrics;

    @Test
    void recordsLifecycleTransitions() {
        OrderingMetricsEventListener listener = new OrderingMetricsEventListener(metrics);
        Instant now = Instant.parse("2026-01-01T00:00:00Z");

        listener.onOrderPlaced(new OrderEvents.OrderPlaced(
                "o-1", "u-1", "m-1", "p-1", null, null, "VND", "a-1", "pm-1", now, now));
        listener.onOrderApproved(new OrderEvents.OrderApproved("o-1", "pay-1", now, now));
        listener.onOrderPreparationConfirmed(
                new OrderEvents.OrderPreparationConfirmed("o-1", "m-1", now, now));
        listener.onOrderShipped(new OrderEvents.OrderShipped("o-1", "s-1", now, now));
        listener.onOrderCompleted(new OrderEvents.OrderCompleted("o-1", now, now));
        listener.onOrderCancelled(new OrderEvents.OrderCancelled("o-1", "USER_CANCELLED", "reason", now, now));
        listener.onOrderAutoCancelled(new OrderEvents.OrderAutoCancelled("o-1", "PAYMENT_TIMEOUT", now, now));
        listener.onOrderRejectedByMerchant(
                new OrderEvents.OrderRejectedByMerchant("o-1", "m-1", "reason", now, now));

        verify(metrics).orderLifecycle("placed");
        verify(metrics).orderLifecycle("approved");
        verify(metrics).orderLifecycle("preparing");
        verify(metrics).orderLifecycle("shipped");
        verify(metrics).orderLifecycle("completed");
        verify(metrics).orderLifecycle("cancelled");
        verify(metrics).orderLifecycle("auto_cancelled");
        verify(metrics).orderLifecycle("rejected");
        verify(metrics).autoCancelled(1);
    }
}
