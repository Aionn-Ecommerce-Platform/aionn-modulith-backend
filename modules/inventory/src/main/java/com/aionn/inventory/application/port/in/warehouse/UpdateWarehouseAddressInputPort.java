package com.aionn.inventory.application.port.in.warehouse;

import com.aionn.inventory.application.dto.warehouse.command.UpdateWarehouseAddressCommand;
import com.aionn.inventory.application.dto.warehouse.result.WarehouseResult;

public interface UpdateWarehouseAddressInputPort {
    WarehouseResult execute(UpdateWarehouseAddressCommand command);
}
