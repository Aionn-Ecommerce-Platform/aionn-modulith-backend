package com.aionn.inventory.adapter.rest.dto.warehouse.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateWarehouseAddressRequest(
                @NotBlank @Size(max = 1000) String address,
                @NotBlank @Size(max = 255) String pickupName,
                @NotBlank @Size(max = 32) String pickupPhone,
                @NotBlank @Size(max = 20) String provinceCode,
                @NotBlank @Size(max = 20) String districtCode,
                @NotBlank @Size(max = 20) String wardCode) {
}
