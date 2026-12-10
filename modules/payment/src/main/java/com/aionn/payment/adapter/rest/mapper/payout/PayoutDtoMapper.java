package com.aionn.payment.adapter.rest.mapper.payout;

import com.aionn.payment.adapter.rest.dto.payout.request.ReconcileCodRequest;
import com.aionn.payment.adapter.rest.dto.payout.request.PayoutRequestBody;
import com.aionn.payment.adapter.rest.dto.payout.response.MerchantBalanceResponse;
import com.aionn.payment.adapter.rest.dto.payout.response.CodReconciliationResponse;
import com.aionn.payment.adapter.rest.dto.payout.response.CodReconciliationStatsResponse;
import com.aionn.payment.adapter.rest.dto.payout.response.PayoutStatsResponse;
import com.aionn.payment.adapter.rest.dto.payout.response.PayoutResponse;
import com.aionn.payment.application.dto.payout.command.ReconcileCodCommand;
import com.aionn.payment.application.dto.payout.command.RequestPayoutCommand;
import com.aionn.payment.application.dto.payout.result.MerchantBalanceResult;
import com.aionn.payment.application.dto.payout.result.MerchantPayoutResult;
import com.aionn.payment.application.dto.payout.result.CodReconciliationResult;
import com.aionn.payment.application.dto.payout.result.CodReconciliationStatsResult;
import com.aionn.payment.application.dto.payout.result.PayoutStatsResult;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface PayoutDtoMapper {

    MerchantBalanceResponse toResponse(MerchantBalanceResult result);

    PayoutResponse toResponse(MerchantPayoutResult result);

    List<PayoutResponse> toResponses(List<MerchantPayoutResult> results);

    CodReconciliationResponse toCodResponse(CodReconciliationResult result);

    CodReconciliationStatsResponse toCodStatsResponse(CodReconciliationStatsResult result);

    PayoutStatsResponse toStatsResponse(PayoutStatsResult result);

    ReconcileCodCommand toCodCommand(String codId, ReconcileCodRequest request);

    List<CodReconciliationResponse> toCodResponses(List<CodReconciliationResult> results);

    @Mapping(target = "currency", expression = "java(request.currency() == null ? \"VND\" : request.currency())")
    RequestPayoutCommand toCommand(String ownerId, PayoutRequestBody request);
}
