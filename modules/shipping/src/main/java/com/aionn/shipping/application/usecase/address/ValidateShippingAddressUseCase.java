package com.aionn.shipping.application.usecase.address;

import com.aionn.shipping.application.dto.address.command.ValidateShippingAddressCommand;
import com.aionn.shipping.application.dto.address.result.ValidatedShippingAddressResult;
import com.aionn.shipping.application.port.in.address.ValidateShippingAddressInputPort;
import com.aionn.shipping.application.port.out.ShippingAddressResolverPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ValidateShippingAddressUseCase implements ValidateShippingAddressInputPort {

    private final ShippingAddressResolverPort addressResolverPort;

    @Override
    public ValidatedShippingAddressResult execute(ValidateShippingAddressCommand command) {
        ShippingAddressResolverPort.ResolvedAddress resolved = addressResolverPort.resolve(
                command.provinceCode(), command.districtCode(), command.wardCode());
        return new ValidatedShippingAddressResult(
                resolved.provinceName(),
                resolved.districtName(),
                resolved.wardName());
    }
}
