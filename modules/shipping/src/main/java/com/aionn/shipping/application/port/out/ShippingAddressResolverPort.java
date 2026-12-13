package com.aionn.shipping.application.port.out;

public interface ShippingAddressResolverPort {

    ResolvedAddress resolve(String provinceCode, String districtCode, String wardCode);

    record ResolvedAddress(
            String provinceName,
            String districtName,
            String wardName) {
    }
}
