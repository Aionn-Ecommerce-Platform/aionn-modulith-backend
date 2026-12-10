package com.aionn.catalog.application.usecase.product;

import com.aionn.catalog.application.dto.product.result.MerchantProductStatsResult;
import com.aionn.catalog.application.port.in.product.GetMerchantProductStatsQueryPort;
import com.aionn.catalog.application.service.ProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetMerchantProductStatsUseCase implements GetMerchantProductStatsQueryPort {

    private final ProductService productService;

    @Override
    @Transactional(readOnly = true)
    public MerchantProductStatsResult execute(String merchantId) {
        ProductService.MerchantProductStats stats = productService.merchantStats(merchantId);
        return new MerchantProductStatsResult(
                stats.total(), stats.published(), stats.variants(), stats.sold());
    }
}
