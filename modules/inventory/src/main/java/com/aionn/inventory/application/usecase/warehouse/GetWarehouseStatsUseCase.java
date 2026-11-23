package com.aionn.inventory.application.usecase.warehouse;

import com.aionn.inventory.application.dto.warehouse.result.WarehouseStatsResult;
import com.aionn.inventory.application.port.in.warehouse.GetWarehouseStatsInputPort;
import com.aionn.inventory.application.service.WarehouseService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetWarehouseStatsUseCase implements GetWarehouseStatsInputPort {

    private final WarehouseService warehouseService;

    @Override
    @Transactional(readOnly = true)
    public WarehouseStatsResult execute(String ownerId) {
        return warehouseService.statsByOwner(ownerId);
    }
}
