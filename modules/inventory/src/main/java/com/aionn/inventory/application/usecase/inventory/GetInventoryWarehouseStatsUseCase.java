package com.aionn.inventory.application.usecase.inventory;

import com.aionn.inventory.application.dto.inventory.result.InventoryWarehouseStatsResult;
import com.aionn.inventory.application.port.in.inventory.GetInventoryWarehouseStatsInputPort;
import com.aionn.inventory.application.port.out.InventoryItemPersistencePort;
import com.aionn.inventory.application.service.InventoryItemService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetInventoryWarehouseStatsUseCase implements GetInventoryWarehouseStatsInputPort {

    private final InventoryItemService inventoryItemService;

    @Override
    @Transactional(readOnly = true)
    public InventoryWarehouseStatsResult execute(String ownerId, String warehouseId) {
        InventoryItemPersistencePort.WarehouseStats stats =
                inventoryItemService.warehouseStats(ownerId, warehouseId);
        return new InventoryWarehouseStatsResult(
                stats.totalSkus(),
                stats.physicalQty(),
                stats.availableQty(),
                stats.reservedQty(),
                stats.lowStockSkus(),
                stats.lockedSkus());
    }
}
