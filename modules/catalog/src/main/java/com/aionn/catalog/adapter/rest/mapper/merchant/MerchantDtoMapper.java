package com.aionn.catalog.adapter.rest.mapper.merchant;

import com.aionn.catalog.adapter.rest.dto.merchant.request.AdminReasonRequest;
import com.aionn.catalog.adapter.rest.dto.merchant.request.RegisterMerchantRequest;
import com.aionn.catalog.adapter.rest.dto.merchant.request.UpdateCommissionRateRequest;
import com.aionn.catalog.adapter.rest.dto.merchant.request.UpdateMerchantProfileRequest;
import com.aionn.catalog.adapter.rest.dto.merchant.response.CommissionRateResponse;
import com.aionn.catalog.adapter.rest.dto.merchant.response.MerchantAnalyticsResponse;
import com.aionn.catalog.adapter.rest.dto.merchant.response.MerchantResponse;
import com.aionn.catalog.adapter.rest.dto.merchant.response.MerchantStorefrontStatsResponse;
import com.aionn.catalog.application.dto.merchant.command.ActivateMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.CloseMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.RegisterMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.SuspendMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.UpdateGlobalCommissionRateCommand;
import com.aionn.catalog.application.dto.merchant.command.UpdateMerchantProfileCommand;
import com.aionn.catalog.application.dto.merchant.result.MerchantAnalyticsResult;
import com.aionn.catalog.application.dto.merchant.result.MerchantResult;
import com.aionn.catalog.application.dto.merchant.query.GetMerchantByOwnerQuery;
import com.aionn.catalog.application.dto.merchant.query.GetMerchantQuery;
import com.aionn.catalog.application.dto.merchant.query.ListMerchantsQuery;
import com.aionn.catalog.application.dto.merchant.result.MerchantStorefrontStatsResult;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface MerchantDtoMapper {

    RegisterMerchantCommand toRegisterMerchantCommand(String ownerId, RegisterMerchantRequest request);

    UpdateMerchantProfileCommand toUpdateMerchantProfileCommand(String merchantId, String ownerId, UpdateMerchantProfileRequest request);

    SuspendMerchantCommand toSuspendMerchantCommand(String merchantId, String adminId, AdminReasonRequest request);

    ActivateMerchantCommand toActivateMerchantCommand(String merchantId, String adminId, AdminReasonRequest request);

    @Mapping(target = "adminOverride", constant = "false")
    CloseMerchantCommand toCloseMerchantCommand(String merchantId, String ownerId, AdminReasonRequest request);

    @Mapping(target = "ownerId", source = "adminId")
    @Mapping(target = "adminOverride", constant = "true")
    CloseMerchantCommand toAdminCloseMerchantCommand(String merchantId, String adminId, AdminReasonRequest request);

    @Mapping(target = "platformCommissionRate", source = "request.commissionRate")
    UpdateGlobalCommissionRateCommand toUpdateGlobalCommissionRateCommand(UpdateCommissionRateRequest request);

    MerchantResponse toResponse(MerchantResult result);

    MerchantAnalyticsResponse toAnalyticsResponse(MerchantAnalyticsResult result);

    default CommissionRateResponse toCommissionRateResponse(java.math.BigDecimal commissionRate) {
        return new CommissionRateResponse(commissionRate);
    }

    MerchantStorefrontStatsResponse toResponse(MerchantStorefrontStatsResult result);

    List<MerchantResponse> toResponses(List<MerchantResult> results);

    default GetMerchantByOwnerQuery toGetByOwnerQuery(String ownerId) {
        return new GetMerchantByOwnerQuery(ownerId);
    }

    default GetMerchantQuery toGetQuery(String merchantId) {
        return new GetMerchantQuery(merchantId);
    }

    default ListMerchantsQuery toListQuery(int page, int size) {
        return new ListMerchantsQuery(OffsetPagination.of(page, size), null, null);
    }

    default ListMerchantsQuery toListQuery(
            int page, int size, String search, String provinceCode) {
        return new ListMerchantsQuery(OffsetPagination.of(page, size), search, provinceCode);
    }
}
