package com.aionn.catalog.adapter.rest.dto.attribute.request;

import jakarta.validation.constraints.NotEmpty;

import java.util.Map;

public record UpdateAttributeTranslationsRequest(
        @NotEmpty Map<String, Map<String, String>> translations) {
}
