package com.aionn.contracts.port.inventory;

import java.util.List;




public interface InventoryRestockPort {

    void restock(String ownerId, String warehouseId, List<Line> lines, String reason);

    record Line(String skuId, int qty) {
    }
}
