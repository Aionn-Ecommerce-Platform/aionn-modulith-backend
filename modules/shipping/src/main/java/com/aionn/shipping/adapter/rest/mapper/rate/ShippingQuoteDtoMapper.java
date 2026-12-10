package com.aionn.shipping.adapter.rest.mapper.rate;

import com.aionn.shipping.adapter.rest.dto.rate.response.ShippingQuoteResponse;
import com.aionn.shipping.application.dto.rate.result.ShippingQuoteResult;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ShippingQuoteDtoMapper {

    ShippingQuoteResponse toResponse(ShippingQuoteResult result);
}
