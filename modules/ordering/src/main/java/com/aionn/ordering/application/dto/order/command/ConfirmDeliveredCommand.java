package com.aionn.ordering.application.dto.order.command;

import com.aionn.sharedkernel.application.command.Command;

public record ConfirmDeliveredCommand(String orderId, String adminId, String reason) implements Command {

    public ConfirmDeliveredCommand(String orderId) {
        this(orderId, null, null);
    }
}
