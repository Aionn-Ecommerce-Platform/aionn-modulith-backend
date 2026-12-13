package com.aionn.shipping.adapter.rest.dto.address.response;

public record AddressValidationResponse(
        String provinceName,
        String districtName,
        String wardName) {
}
