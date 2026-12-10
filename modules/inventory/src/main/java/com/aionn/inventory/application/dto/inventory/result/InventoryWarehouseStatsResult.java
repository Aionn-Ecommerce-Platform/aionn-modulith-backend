package com.aionn.inventory.application.dto.inventory.result;

public record InventoryWarehouseStatsResult(
        long totalSkus,
        long physicalQty,
        long availableQty,
        long reservedQty,
        long lowStockSkus,
        long lockedSkus) {
}
