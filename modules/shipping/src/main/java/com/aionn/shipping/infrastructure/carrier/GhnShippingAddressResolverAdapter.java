package com.aionn.shipping.infrastructure.carrier;

import com.aionn.shipping.application.port.out.ShippingAddressResolverPort;
import com.aionn.shipping.domain.valueobject.ShipmentAddress;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class GhnShippingAddressResolverAdapter implements ShippingAddressResolverPort {

    private final GhnAddressResolver resolver;

    @Override
    public ResolvedAddress resolve(String provinceCode, String districtCode, String wardCode) {
        ShipmentAddress address = new ShipmentAddress(
                null, null, null, wardCode, districtCode, provinceCode, "VN");
        GhnAddressResolver.ResolvedGhn resolved = resolver.resolve(address);
        return new ResolvedAddress(
                resolved.provinceName(), resolved.districtName(), resolved.wardName());
    }
}
