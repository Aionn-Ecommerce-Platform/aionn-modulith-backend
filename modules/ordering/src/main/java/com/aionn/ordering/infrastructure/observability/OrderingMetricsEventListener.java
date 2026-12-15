package com.aionn.ordering.infrastructure.observability;

import com.aionn.ordering.application.port.out.observability.OrderingMetricsPort;
import com.aionn.ordering.domain.event.OrderEvents;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OrderingMetricsEventListener {

    private final OrderingMetricsPort metrics;

    @EventListener
    public void onOrderPlaced(OrderEvents.OrderPlaced event) {
        metrics.orderLifecycle("placed");
    }

    @EventListener
    public void onOrderApproved(OrderEvents.OrderApproved event) {
        metrics.orderLifecycle("approved");
    }

    @EventListener
    public void onOrderPreparationConfirmed(OrderEvents.OrderPreparationConfirmed event) {
        metrics.orderLifecycle("preparing");
    }

    @EventListener
    public void onOrderShipped(OrderEvents.OrderShipped event) {
        metrics.orderLifecycle("shipped");
    }

    @EventListener
    public void onOrderCompleted(OrderEvents.OrderCompleted event) {
        metrics.orderLifecycle("completed");
    }

    @EventListener
    public void onOrderCancelled(OrderEvents.OrderCancelled event) {
        metrics.orderLifecycle("cancelled");
    }

    @EventListener
    public void onOrderAutoCancelled(OrderEvents.OrderAutoCancelled event) {
        metrics.orderLifecycle("auto_cancelled");
        metrics.autoCancelled(1);
    }

    @EventListener
    public void onOrderRejectedByMerchant(OrderEvents.OrderRejectedByMerchant event) {
        metrics.orderLifecycle("rejected");
    }
}
