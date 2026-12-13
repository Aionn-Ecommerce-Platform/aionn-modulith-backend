package com.aionn.contracts.port.shipping;

import java.util.Optional;

public interface WarehouseAddressValidationPort {

    Optional<String> validate(String provinceCode, String districtCode, String wardCode);
}
