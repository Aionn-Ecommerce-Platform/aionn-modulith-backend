package com.aionn.ordering.application.dto.order.command;

import com.aionn.sharedkernel.application.command.Command;

public record AdminCancelOrderCommand(String orderId, String adminId, String reason) implements Command {
}
