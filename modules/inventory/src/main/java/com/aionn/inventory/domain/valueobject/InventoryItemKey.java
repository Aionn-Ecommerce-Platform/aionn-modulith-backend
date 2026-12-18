package com.aionn.inventory.domain.valueobject;

import java.util.Objects;






public record InventoryItemKey(String skuId, String warehouseId) {
    public InventoryItemKey {
        Objects.requireNonNull(skuId, "skuId");
        Objects.requireNonNull(warehouseId, "warehouseId");
    }
}

