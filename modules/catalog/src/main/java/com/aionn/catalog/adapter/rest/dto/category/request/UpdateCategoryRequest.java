package com.aionn.catalog.adapter.rest.dto.category.request;

import jakarta.validation.constraints.Size;

import java.util.Map;

public record UpdateCategoryRequest(
        @Size(min = 1, max = 150) String name,
        @Size(max = 2048) String iconUrl,
        Boolean active,
        Map<String, @Size(max = 150) String> translations) {

    public UpdateCategoryRequest(String name, String iconUrl, Boolean active) {
        this(name, iconUrl, active, null);
    }
}

