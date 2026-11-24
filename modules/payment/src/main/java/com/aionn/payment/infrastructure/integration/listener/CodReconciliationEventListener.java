package com.aionn.payment.infrastructure.integration.listener;

import com.aionn.contracts.event.shipping.ShipmentRegisteredIntegrationEvent;
import com.aionn.payment.application.service.CodReconciliationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class CodReconciliationEventListener {

    private final CodReconciliationService codReconciliationService;

    @EventListener
    public void on(ShipmentRegisteredIntegrationEvent event) {
        try {
            codReconciliationService.registerShipment(
                    event.shipmentId(), event.orderId(), event.trackingCode());
        } catch (RuntimeException ex) {
            log.error("COD reconciliation: failed to register shipment {} for order {}",
                    event.shipmentId(), event.orderId(), ex);
        }
    }
}
