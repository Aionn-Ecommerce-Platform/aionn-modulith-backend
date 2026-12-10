package com.aionn.inventory.infrastructure.integration.warehouse;

import com.aionn.contracts.port.inventory.WarehousePickupQueryPort;
import com.aionn.inventory.application.port.out.WarehousePersistencePort;
import com.aionn.inventory.domain.model.Warehouse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class InventoryWarehousePickupQueryAdapter implements WarehousePickupQueryPort {

    private final WarehousePersistencePort warehousePersistencePort;

    @Override
    public Optional<PickupAddress> findPickupAddress(String warehouseId) {
        if (warehouseId == null || warehouseId.isBlank()) {
            return Optional.empty();
        }
        return warehousePersistencePort.findById(warehouseId)
                .filter(Warehouse::hasPickupAddress)
                .map(w -> new PickupAddress(
                        w.getWarehouseId(),
                        w.getMerchantId(),
                        w.getPickupName(),
                        w.getPickupPhone(),
                        w.getAddress(),
                        w.getProvinceCode(),
                        w.getDistrictCode(),
                        w.getWardCode()));
    }
}
