package com.aionn.contracts.port.inventory;

import java.util.Optional;

/**
 * Read-only lookup used by shipping to resolve the parcel pickup location.
 */
public interface WarehousePickupQueryPort {

    Optional<PickupAddress> findPickupAddress(String warehouseId);

    record PickupAddress(
            String warehouseId,
            String merchantId,
            String name,
            String phone,
            String addressLine,
            String provinceCode,
            String districtCode,
            String wardCode) {
    }
}
