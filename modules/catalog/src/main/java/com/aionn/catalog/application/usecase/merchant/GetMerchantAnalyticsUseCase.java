package com.aionn.catalog.application.usecase.merchant;

import com.aionn.catalog.application.dto.merchant.result.MerchantAnalyticsResult;
import com.aionn.catalog.application.port.in.merchant.GetMerchantAnalyticsInputPort;
import com.aionn.catalog.application.service.MerchantService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class GetMerchantAnalyticsUseCase implements GetMerchantAnalyticsInputPort {

    private final MerchantService merchantService;

    @Override
    @Transactional(readOnly = true)
    public MerchantAnalyticsResult execute(LocalDate from, LocalDate to) {
        return merchantService.adminAnalytics(from, to);
    }
}
