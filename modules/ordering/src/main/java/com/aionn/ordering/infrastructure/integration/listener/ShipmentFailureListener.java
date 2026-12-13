package com.aionn.ordering.infrastructure.integration.listener;

import com.aionn.contracts.event.shipping.ShipmentCancelledIntegrationEvent;
import com.aionn.contracts.event.shipping.ShipmentDeliveryFailedIntegrationEvent;
import com.aionn.contracts.event.shipping.ShipmentReturnedIntegrationEvent;
import com.aionn.ordering.application.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ShipmentFailureListener {

    /** Give the carrier a few attempts before cancelling and refunding. */
    private static final int MAX_DELIVERY_ATTEMPTS = 3;

    private final OrderService orderService;

    @EventListener
    public void on(ShipmentDeliveryFailedIntegrationEvent event) {
        log.warn("Shipment {} delivery attempt {} failed for order {}: {}", event.shipmentId(),
                event.attemptCount(), event.orderId(), event.reason());
        if (event.attemptCount() >= MAX_DELIVERY_ATTEMPTS) {
            try {
                orderService.handleCarrierReturn(event.orderId(), event.shipmentId(),
                        "Delivery failed after " + event.attemptCount() + " attempts");
            } catch (RuntimeException ex) {
                log.error("Could not cancel/refund order {} after final delivery failure",
                        event.orderId(), ex);
                throw ex;
            }
        }
    }

    @EventListener
    public void on(ShipmentReturnedIntegrationEvent event) {
        log.error("Shipment {} was returned for order {}: {}; cancelling and refunding eligible payment",
                event.shipmentId(), event.orderId(), event.reason());
        try {
            orderService.handleCarrierReturn(event.orderId(), event.shipmentId(), event.reason());
        } catch (RuntimeException ex) {
            log.error("Could not cancel/refund order {} after carrier return", event.orderId(), ex);
            throw ex;
        }
    }

    @EventListener
    public void on(ShipmentCancelledIntegrationEvent event) {
        log.warn("Shipment {} cancelled for order {}: {}", event.shipmentId(), event.orderId(),
                event.reason());
    }
}
