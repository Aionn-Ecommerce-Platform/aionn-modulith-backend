package com.aionn.catalog.application.dto.category.result;

import java.time.Instant;
import java.util.Map;

public record CategoryResult(
        String categoryId,
        String parentId,
        String name,
        String slug,
        String iconUrl,
        boolean active,
        Instant createdAt,
        Instant updatedAt,
        Map<String, String> translations) {

    public CategoryResult(String categoryId, String parentId, String name, String slug,
            String iconUrl, boolean active, Instant createdAt, Instant updatedAt) {
        this(categoryId, parentId, name, slug, iconUrl, active, createdAt, updatedAt, Map.of());
    }
}

