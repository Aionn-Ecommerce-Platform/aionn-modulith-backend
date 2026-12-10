package com.aionn.catalog.application.dto.merchant.result;

import java.util.List;

public record MerchantAnalyticsResult(
        long total,
        long active,
        long suspended,
        long closed,
        List<SignupPoint> signupTrend) {

    public record SignupPoint(String date, long count) {
    }
}
