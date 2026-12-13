package com.aionn.shipping.infrastructure.carrier;

import com.aionn.contracts.port.shipping.WarehouseAddressValidationPort;
import com.aionn.shipping.application.port.out.ShippingAddressResolverPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class GhnWarehouseAddressValidationAdapter implements WarehouseAddressValidationPort {

    private final ShippingAddressResolverPort resolverPort;

    @Override
    public Optional<String> validate(String provinceCode, String districtCode, String wardCode) {
        try {
            resolverPort.resolve(provinceCode, districtCode, wardCode);
            return Optional.empty();
        } catch (RuntimeException ex) {
            String message = ex.getMessage();
            String reason = message == null || message.isBlank()
                    ? "The carrier cannot resolve this pickup address"
                    : message;
            log.debug("Carrier rejected pickup address codes {}/{}/{}: {}",
                    provinceCode, districtCode, wardCode, reason);
            return Optional.of(reason);
        }
    }
}
