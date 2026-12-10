package com.aionn.inventory.adapter.rest.dto.warehouse.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * Merchant id is derived from the authenticated user, not the request body,
 * so callers cannot create a warehouse under a foreign merchant.
 */
public record CreateWarehouseRequest(
                @Size(max = 1000) String address,
                @Size(max = 255) String pickupName,
                @Size(max = 32) String pickupPhone,
                @Size(max = 20) String provinceCode,
                @Size(max = 20) String districtCode,
                @Size(max = 20) String wardCode,
                @Min(0) int priorityLevel) {

        public CreateWarehouseRequest(String address, int priorityLevel) {
                this(address, null, null, null, null, null, priorityLevel);
        }
}
