package com.aionn.catalog.application.dto.merchant.command;

import com.aionn.sharedkernel.application.command.Command;

public record RegisterMerchantCommand(
        String ownerId,
        String name,
        String description,
        String provinceCode,
        String businessType,
        String taxCode,
        String pickupAddress,
        String contactPhone,
        boolean acceptSellerTerms) implements Command {
}
