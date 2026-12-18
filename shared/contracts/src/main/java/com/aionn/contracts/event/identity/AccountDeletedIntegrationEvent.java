package com.aionn.contracts.event.identity;

import com.aionn.contracts.event.IntegrationEvent;

import java.time.Instant;







public record AccountDeletedIntegrationEvent(
        String eventId,
        String userId,
        Instant occurredAt) implements IntegrationEvent.UserScoped {

    public AccountDeletedIntegrationEvent {
        eventId = IntegrationEvent.requireEventId(eventId);
        occurredAt = IntegrationEvent.defaultOccurredAt(occurredAt);
    }
}
