package com.aionn.catalog.application.dto.attribute.result;

import java.time.Instant;
import java.util.Map;

public record AttributeTemplateResult(
        String templateId,
        String categoryId,
        Map<String, Boolean> attributes,
        Map<String, Map<String, String>> translations,
        Instant createdAt,
        Instant updatedAt) {

    public AttributeTemplateResult(
            String templateId,
            String categoryId,
            Map<String, Boolean> attributes,
            Instant createdAt,
            Instant updatedAt) {
        this(templateId, categoryId, attributes, Map.of(), createdAt, updatedAt);
    }
}

