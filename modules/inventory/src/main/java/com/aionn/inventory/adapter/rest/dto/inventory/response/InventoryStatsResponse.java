package com.aionn.inventory.adapter.rest.dto.inventory.response;

public record InventoryStatsResponse(
        long totalSkus,
        long physicalQty,
        long availableQty,
        long reservedQty,
        long lowStockSkus,
        long lockedSkus) {
}
