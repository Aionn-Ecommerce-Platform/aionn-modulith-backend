package com.aionn.inventory.application.dto.warehouse.command;

import com.aionn.sharedkernel.application.command.Command;

public record CreateWarehouseCommand(
        String merchantId,
        String address,
        String pickupName,
        String pickupPhone,
        String provinceCode,
        String districtCode,
        String wardCode,
        int priorityLevel) implements Command {

    public CreateWarehouseCommand(String merchantId, String address, int priorityLevel) {
        this(merchantId, address, null, null, null, null, null, priorityLevel);
    }
}
