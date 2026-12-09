package com.aionn.catalog.application.dto.attribute.command;

import com.aionn.sharedkernel.application.command.Command;

import java.util.Map;

public record UpdateAttributeTranslationsCommand(
        String templateId,
        Map<String, Map<String, String>> translations) implements Command {
}
