package com.aionn.contracts.event.catalog;

import com.aionn.contracts.event.IntegrationEvent;

import java.time.Instant;
import java.util.List;






public record ProductViewedIntegrationEvent(
        String eventId,
        String productId,
        String userId,
        String brandId,
        List<String> categoryIds,
        Instant occurredAt) implements IntegrationEvent.ProductScoped {

    public ProductViewedIntegrationEvent {
        eventId = IntegrationEvent.requireEventId(eventId);
        categoryIds = IntegrationEvent.freezeList(categoryIds, "categoryIds");
        occurredAt = IntegrationEvent.defaultOccurredAt(occurredAt);
    }
}
