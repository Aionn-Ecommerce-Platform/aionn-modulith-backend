package com.aionn.catalog.adapter.rest.dto.attribute.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;
import java.util.Map;

public record CreateAttributeTemplateRequest(
                @NotBlank String categoryId,
                @NotEmpty List<@NotBlank String> attributeKeys,
                Map<String, Map<String, String>> translations) {

        public CreateAttributeTemplateRequest(String categoryId, List<String> attributeKeys) {
                this(categoryId, attributeKeys, Map.of());
        }
}
