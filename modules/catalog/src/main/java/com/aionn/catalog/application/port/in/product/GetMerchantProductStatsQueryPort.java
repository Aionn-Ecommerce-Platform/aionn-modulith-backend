package com.aionn.catalog.application.port.in.product;

import com.aionn.catalog.application.dto.product.result.MerchantProductStatsResult;

public interface GetMerchantProductStatsQueryPort {

    MerchantProductStatsResult execute(String merchantId);
}
