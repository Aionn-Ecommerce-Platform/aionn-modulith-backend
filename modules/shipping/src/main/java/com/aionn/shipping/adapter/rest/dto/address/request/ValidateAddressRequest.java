package com.aionn.shipping.adapter.rest.dto.address.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ValidateAddressRequest(
        @NotBlank @Size(max = 20) String provinceCode,
        @NotBlank @Size(max = 20) String districtCode,
        @NotBlank @Size(max = 20) String wardCode) {
}
