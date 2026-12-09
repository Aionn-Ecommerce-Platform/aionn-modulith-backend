package com.aionn.catalog.application.dto.category.command;

import com.aionn.sharedkernel.application.command.Command;

public record UpdateCategoryCommand(
                String categoryId,
                String name,
                String iconUrl,
                Boolean active,
                java.util.Map<String, String> translations) implements Command {

    public UpdateCategoryCommand(String categoryId, String name, String iconUrl, Boolean active) {
        this(categoryId, name, iconUrl, active, null);
    }
}
