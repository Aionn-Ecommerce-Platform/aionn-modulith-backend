package com.aionn.catalog.adapter.rest.dto.attribute.response;

import java.time.Instant;
import java.util.Map;

public record AttributeTemplateResponse(
        String templateId,
        String categoryId,
        Map<String, Boolean> attributes,
        Map<String, Map<String, String>> translations,
        Instant createdAt,
        Instant updatedAt) {

    public AttributeTemplateResponse(
            String templateId,
            String categoryId,
            Map<String, Boolean> attributes,
            Instant createdAt,
            Instant updatedAt) {
        this(templateId, categoryId, attributes, Map.of(), createdAt, updatedAt);
    }
}
