package com.aionn.inventory.application.dto.warehouse.command;

import com.aionn.sharedkernel.application.command.Command;

public record UpdateWarehouseAddressCommand(
        String warehouseId,
        String ownerId,
        String address,
        String pickupName,
        String pickupPhone,
        String provinceCode,
        String districtCode,
        String wardCode) implements Command {
}
