package com.aionn.inventory.application.port.in.warehouse;

import com.aionn.inventory.application.dto.warehouse.result.WarehouseStatsResult;

public interface GetWarehouseStatsInputPort {
    WarehouseStatsResult execute(String ownerId);
}
