package com.aionn.contracts.event.ordering;

import com.aionn.contracts.event.IntegrationEvent;

import java.time.Instant;






public record CartItemAddedIntegrationEvent(
        String eventId,
        String userId,
        String cartId,
        String skuId,
        int quantity,
        Instant occurredAt) implements IntegrationEvent.UserScoped {

    public CartItemAddedIntegrationEvent {
        eventId = IntegrationEvent.requireEventId(eventId);
        occurredAt = IntegrationEvent.defaultOccurredAt(occurredAt);
    }
}
