package com.aionn.catalog.adapter.rest.dto.attribute.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;
import java.util.Map;

public record AddAttributeKeysRequest(
        @NotEmpty List<@NotBlank String> attributeKeys,
        Map<String, Map<String, String>> translations) {

    public AddAttributeKeysRequest(List<String> attributeKeys) {
        this(attributeKeys, Map.of());
    }
}
