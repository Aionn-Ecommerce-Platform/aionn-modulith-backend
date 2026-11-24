package com.aionn.shipping.infrastructure.integration;

import com.aionn.shipping.application.port.out.integration.ShippingIntegrationEventPublisherPort;
import com.aionn.contracts.event.shipping.ShipmentCancelledIntegrationEvent;
import com.aionn.contracts.event.shipping.ShipmentDeliveredIntegrationEvent;
import com.aionn.contracts.event.shipping.ShipmentDeliveryFailedIntegrationEvent;
import com.aionn.contracts.event.shipping.ShipmentDispatchedIntegrationEvent;
import com.aionn.contracts.event.shipping.ShipmentRegisteredIntegrationEvent;
import com.aionn.contracts.event.shipping.ShipmentReturnedIntegrationEvent;
import com.aionn.contracts.publisher.IntegrationEventPublisher;
import com.aionn.sharedkernel.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

@Component
@RequiredArgsConstructor
public class ShippingIntegrationEventPublisher implements ShippingIntegrationEventPublisherPort {

    private final IntegrationEventPublisher integrationEventPublisher;
    private final Clock clock;

    @Override
    public void publishRegistered(String shipmentId, String orderId, String trackingCode, String carrierOrderId) {
        integrationEventPublisher.publish(new ShipmentRegisteredIntegrationEvent(
                IdGenerator.ulid(), shipmentId, orderId, trackingCode, carrierOrderId, clock.instant()));
    }

    @Override
    public void publishDispatched(String shipmentId, String orderId, String trackingCode) {
        integrationEventPublisher.publish(new ShipmentDispatchedIntegrationEvent(
                IdGenerator.ulid(), shipmentId, orderId, trackingCode, clock.instant()));
    }

    @Override
    public void publishDelivered(String shipmentId, String orderId, String signatureUrl, Instant deliveredAt) {
        publishDelivered(shipmentId, orderId, null, signatureUrl, deliveredAt, null, false);
    }

    @Override
    public void publishDelivered(
            String shipmentId,
            String orderId,
            String userId,
            String signatureUrl,
            Instant deliveredAt,
            Instant expectedDeliveryDate,
            boolean lateDelivery) {
        integrationEventPublisher.publish(new ShipmentDeliveredIntegrationEvent(
                IdGenerator.ulid(),
                shipmentId,
                orderId,
                userId,
                signatureUrl,
                deliveredAt,
                expectedDeliveryDate,
                lateDelivery,
                clock.instant()));
    }

    @Override
    public void publishDeliveryFailed(String shipmentId, String orderId, String userId, String reason,
            int attemptCount) {
        integrationEventPublisher.publish(new ShipmentDeliveryFailedIntegrationEvent(
                IdGenerator.ulid(), shipmentId, orderId, userId, reason, attemptCount, clock.instant()));
    }

    @Override
    public void publishCancelled(String shipmentId, String orderId, String reason) {
        integrationEventPublisher.publish(new ShipmentCancelledIntegrationEvent(
                IdGenerator.ulid(), shipmentId, orderId, reason, clock.instant()));
    }

    @Override
    public void publishReturned(String shipmentId, String orderId, String userId, String merchantId,
            String reason) {
        integrationEventPublisher.publish(new ShipmentReturnedIntegrationEvent(
                IdGenerator.ulid(), shipmentId, orderId, userId, merchantId, reason, clock.instant()));
    }
}
