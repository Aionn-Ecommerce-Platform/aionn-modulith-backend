package com.aionn.shipping.application.port.out;

import com.aionn.shipping.application.dto.common.PageResult;
import com.aionn.shipping.domain.model.ShippingRate;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;

import java.util.Optional;

public interface ShippingRatePersistencePort {

    ShippingRate save(ShippingRate rate);

    Optional<ShippingRate> findById(String rateId);

    Optional<ShippingRate> findByZoneCode(String zoneCode);

    PageResult<ShippingRate> searchByZone(String zoneCode, OffsetPagination pagination);
}
