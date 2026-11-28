package com.aionn.inventory.application.dto.warehouse.result;

public record WarehouseStatsResult(
        long total,
        long active,
        long inactive,
        long suspended) {
}
