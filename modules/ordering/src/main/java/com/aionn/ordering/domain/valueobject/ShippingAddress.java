package com.aionn.ordering.domain.valueobject;






public record ShippingAddress(
        String addressId,
        String fullName,
        String phone,
        String addressLine,
        String wardCode,
        String districtCode,
        String provinceCode,
        String countryCode) {
}

