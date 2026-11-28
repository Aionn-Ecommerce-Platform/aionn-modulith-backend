package com.aionn.shipping.adapter.rest.mapper.rate;

import com.aionn.shipping.adapter.rest.dto.rate.request.ConfigureRateRequest;
import com.aionn.shipping.adapter.rest.dto.rate.request.UpdateRateRequest;
import com.aionn.shipping.adapter.rest.dto.rate.response.ShippingQuoteResponse;
import com.aionn.shipping.adapter.rest.dto.rate.response.ShippingRateResponse;
import com.aionn.shipping.application.dto.rate.command.ConfigureRateCommand;
import com.aionn.shipping.application.dto.rate.command.UpdateRateCommand;
import com.aionn.shipping.application.dto.rate.query.ListRatesQuery;
import com.aionn.shipping.application.dto.rate.result.ShippingQuoteResult;
import com.aionn.shipping.application.dto.rate.result.ShippingRateResult;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface ShippingRateDtoMapper {
    ShippingQuoteResponse toResponse(ShippingQuoteResult result);
    ShippingRateResponse toResponse(ShippingRateResult result);

    List<ShippingRateResponse> toResponses(List<ShippingRateResult> results);

    ConfigureRateCommand toCommand(ConfigureRateRequest request);
    UpdateRateCommand toCommand(UpdateRateRequest request, String rateId);

    default ListRatesQuery toListQuery(String zoneCode, int page, int size) {
        return new ListRatesQuery(zoneCode, page, size);
    }
}
