package com.aionn.catalog.application.dto.product.command;

import com.aionn.sharedkernel.application.command.Command;

public record UndeleteProductCommand(String productId, String merchantId) implements Command {
}
