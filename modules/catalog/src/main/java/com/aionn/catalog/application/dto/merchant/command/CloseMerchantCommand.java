package com.aionn.catalog.application.dto.merchant.command;

import com.aionn.sharedkernel.application.command.Command;

public record CloseMerchantCommand(
        String merchantId,
        String ownerId,
        String reason,
        boolean adminOverride) implements Command {

    public CloseMerchantCommand(String merchantId, String ownerId, String reason) {
        this(merchantId, ownerId, reason, false);
    }
}
