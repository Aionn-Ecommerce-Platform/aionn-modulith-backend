package com.aionn.inventory.infrastructure.integration.inventory;

import com.aionn.contracts.port.inventory.InventoryRestockPort;
import com.aionn.inventory.application.dto.inventory.command.ManualAdjustmentCommand;
import com.aionn.inventory.application.service.InventoryItemService;
import com.aionn.inventory.domain.valueobject.AdjustmentType;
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
            inventoryItemService.manualAdjustment(new ManualAdjustmentCommand(
                    ownerId, line.skuId(), warehouseId, line.qty(),
                    AdjustmentType.MANUAL_INCREASE, reason));
        }
    }
}
