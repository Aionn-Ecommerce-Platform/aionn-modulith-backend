package com.aionn.shipping.application.dto.address.command;

import com.aionn.sharedkernel.application.command.Command;

public record ValidateShippingAddressCommand(
        String provinceCode,
        String districtCode,
        String wardCode) implements Command {
}
