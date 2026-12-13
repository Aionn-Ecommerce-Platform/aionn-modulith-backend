package com.aionn.shipping.infrastructure.carrier;

import com.aionn.contracts.port.shipping.WarehouseAddressValidationPort;
import com.aionn.shipping.application.port.out.ShippingAddressResolverPort;
import com.aionn.shipping.domain.exception.ShippingErrorCode;
import com.aionn.shipping.domain.exception.ShippingException;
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
        } catch (ShippingException ex) {
            if (!ShippingErrorCode.INVALID_ARGUMENT.getCode().equals(ex.getErrorCode())) {
                // Carrier outage or gateway failure: keep it a service error so the
                // merchant retries instead of "fixing" valid address codes.
                throw ex;
            }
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
