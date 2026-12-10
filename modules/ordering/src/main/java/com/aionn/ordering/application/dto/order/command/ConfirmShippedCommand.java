package com.aionn.ordering.application.dto.order.command;

import com.aionn.sharedkernel.application.command.Command;

public record ConfirmShippedCommand(String orderId, String shipmentId, String adminId, String reason)
        implements Command {

    public ConfirmShippedCommand(String orderId, String shipmentId) {
        this(orderId, shipmentId, null, null);
    }
}
