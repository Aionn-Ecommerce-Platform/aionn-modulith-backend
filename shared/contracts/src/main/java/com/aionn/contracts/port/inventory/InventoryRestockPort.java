package com.aionn.contracts.port.inventory;

import java.util.List;

/**
 * Adds returned goods back to a warehouse after the merchant confirms receipt.
 */
public interface InventoryRestockPort {

    void restock(String ownerId, String warehouseId, List<Line> lines, String reason);

    record Line(String skuId, int qty) {
    }
}
