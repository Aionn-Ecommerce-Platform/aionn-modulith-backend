package com.aionn.inventory.application.dto.warehouse.result;

import java.time.Instant;

public record WarehouseResult(
        String warehouseId,
        String merchantId,
        String address,
        String pickupName,
        String pickupPhone,
        String provinceCode,
        String districtCode,
        String wardCode,
        int priorityLevel,
        String status,
        Instant createdAt,
        Instant updatedAt) {
}
