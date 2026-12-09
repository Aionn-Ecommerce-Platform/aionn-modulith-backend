package com.aionn.inventory.application.usecase.inventory;

import com.aionn.inventory.application.dto.inventory.result.InventoryWarehouseStatsResult;
import com.aionn.inventory.application.port.in.inventory.GetAdminInventoryStatsInputPort;
import com.aionn.inventory.application.port.out.InventoryItemPersistencePort;
import com.aionn.inventory.application.service.InventoryItemService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetAdminInventoryStatsUseCase implements GetAdminInventoryStatsInputPort {

    private final InventoryItemService inventoryItemService;

    @Override
    @Transactional(readOnly = true)
    public InventoryWarehouseStatsResult execute() {
        InventoryItemPersistencePort.WarehouseStats stats = inventoryItemService.adminStats();
        return new InventoryWarehouseStatsResult(
                stats.totalSkus(),
                stats.physicalQty(),
                stats.availableQty(),
                stats.reservedQty(),
                stats.lowStockSkus(),
                stats.lockedSkus());
    }
}
