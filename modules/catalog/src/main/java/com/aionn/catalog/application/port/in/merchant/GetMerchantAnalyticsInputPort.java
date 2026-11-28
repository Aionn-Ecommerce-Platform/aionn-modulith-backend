package com.aionn.catalog.application.port.in.merchant;

import com.aionn.catalog.application.dto.merchant.result.MerchantAnalyticsResult;

import java.time.LocalDate;

public interface GetMerchantAnalyticsInputPort {

    MerchantAnalyticsResult execute(LocalDate from, LocalDate to);
}
