package com.aionn.catalog.infrastructure.persistence.mapper;

import com.aionn.catalog.domain.model.AttributeTemplate;
import com.aionn.catalog.infrastructure.persistence.entity.AttributeTemplateEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

import java.util.LinkedHashMap;
import java.util.Map;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface AttributeTemplateDomainMapper {

    @Mapping(target = "attributes", expression = "java(toAttributesJson(template))")
    AttributeTemplateEntity toEntity(AttributeTemplate template);

    default AttributeTemplate toDomain(AttributeTemplateEntity entity) {
        if (entity == null) {
            return null;
        }
        Map<String, AttributeTemplate.AttributeDefinition> defs = new LinkedHashMap<>();
        if (entity.getAttributes() != null) {
            entity.getAttributes().forEach((key, value) -> {
                if (value instanceof Boolean filterable) {
                    defs.put(key, new AttributeTemplate.AttributeDefinition(key, Map.of(), filterable));
                    return;
                }
                if (value instanceof Map<?, ?> node) {
                    boolean filterable = Boolean.TRUE.equals(node.get("filterable"));
                    Map<String, String> translations = new LinkedHashMap<>();
                    Object labels = node.get("labels");
                    if (labels instanceof Map<?, ?> labelMap) {
                        labelMap.forEach((locale, label) -> {
                            if (locale != null && label != null) {
                                translations.put(String.valueOf(locale), String.valueOf(label));
                            }
                        });
                    }
                    defs.put(key, new AttributeTemplate.AttributeDefinition(key, translations, filterable));
                }
            });
        }
        return new AttributeTemplate(
                entity.getTemplateId(),
                entity.getCategoryId(),
                defs,
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    default Map<String, Object> toAttributesJson(AttributeTemplate template) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        template.snapshot().forEach((key, definition) -> {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("filterable", definition.filterable());
            if (definition.translations() != null && !definition.translations().isEmpty()) {
                node.put("labels", definition.translations());
            }
            attributes.put(key, node);
        });
        return attributes;
    }
}
