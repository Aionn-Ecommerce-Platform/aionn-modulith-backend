package com.aionn.shipping.application.port.in.address;

import com.aionn.shipping.application.dto.address.command.ValidateShippingAddressCommand;
import com.aionn.shipping.application.dto.address.result.ValidatedShippingAddressResult;

public interface ValidateShippingAddressInputPort {
    ValidatedShippingAddressResult execute(ValidateShippingAddressCommand command);
}
