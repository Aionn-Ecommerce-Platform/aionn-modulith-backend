package com.aionn.inventory.adapter.rest.dto.warehouse.response;

public record WarehouseStatsResponse(
        long total,
        long active,
        long inactive,
        long suspended) {
}
