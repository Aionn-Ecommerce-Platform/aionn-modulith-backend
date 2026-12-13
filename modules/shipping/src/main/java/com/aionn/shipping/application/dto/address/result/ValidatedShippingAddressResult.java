package com.aionn.shipping.application.dto.address.result;

public record ValidatedShippingAddressResult(
        String provinceName,
        String districtName,
        String wardName) {
}
