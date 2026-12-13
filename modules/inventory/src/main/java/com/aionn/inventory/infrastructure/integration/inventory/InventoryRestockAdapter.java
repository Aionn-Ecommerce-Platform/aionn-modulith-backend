package com.aionn.inventory.infrastructure.integration.inventory;

import com.aionn.contracts.port.inventory.InventoryRestockPort;
import com.aionn.inventory.application.service.InventoryItemService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class InventoryRestockAdapter implements InventoryRestockPort {

    private final InventoryItemService inventoryItemService;

    @Override
    public void restock(String ownerId, String warehouseId, java.util.List<Line> lines, String reason) {
        for (Line line : lines) {
            if (line.qty() <= 0) {
                continue;
            }
            inventoryItemService.restockReturned(ownerId, line.skuId(), warehouseId, line.qty(), reason);
        }
    }
}
