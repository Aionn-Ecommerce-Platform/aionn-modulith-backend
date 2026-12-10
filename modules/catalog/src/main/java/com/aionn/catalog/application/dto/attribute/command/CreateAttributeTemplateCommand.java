package com.aionn.catalog.application.dto.attribute.command;

import com.aionn.sharedkernel.application.command.Command;

import java.util.List;
import java.util.Map;

public record CreateAttributeTemplateCommand(
        String categoryId,
        List<String> attributeKeys,
        Map<String, Map<String, String>> translations) implements Command {

    public CreateAttributeTemplateCommand(String categoryId, List<String> attributeKeys) {
        this(categoryId, attributeKeys, Map.of());
    }
}
