package com.aionn.inventory.application.port.in.inventory;

import com.aionn.inventory.application.dto.inventory.result.InventoryWarehouseStatsResult;

public interface GetInventoryWarehouseStatsInputPort {
    InventoryWarehouseStatsResult execute(String ownerId, String warehouseId);
}
