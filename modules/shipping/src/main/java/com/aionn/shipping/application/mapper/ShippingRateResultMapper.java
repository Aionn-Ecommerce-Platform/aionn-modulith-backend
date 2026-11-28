package com.aionn.shipping.application.mapper;

import com.aionn.shipping.application.dto.rate.result.ShippingRateResult;
import com.aionn.shipping.domain.model.ShippingRate;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

import java.util.List;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface ShippingRateResultMapper {

    ShippingRateResult toResult(ShippingRate rate);

    List<ShippingRateResult> toResults(List<ShippingRate> rates);
}
