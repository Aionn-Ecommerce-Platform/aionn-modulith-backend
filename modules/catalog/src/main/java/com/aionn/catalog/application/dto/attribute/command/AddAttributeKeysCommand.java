package com.aionn.catalog.application.dto.attribute.command;

import com.aionn.sharedkernel.application.command.Command;

import java.util.List;
import java.util.Map;

public record AddAttributeKeysCommand(
        String templateId,
        List<String> attributeKeys,
        Map<String, Map<String, String>> translations) implements Command {

    public AddAttributeKeysCommand(String templateId, List<String> attributeKeys) {
        this(templateId, attributeKeys, Map.of());
    }
}
