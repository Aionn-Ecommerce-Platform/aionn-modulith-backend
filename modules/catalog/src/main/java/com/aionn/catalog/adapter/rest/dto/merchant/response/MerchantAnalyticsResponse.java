package com.aionn.catalog.adapter.rest.dto.merchant.response;

import java.util.List;

public record MerchantAnalyticsResponse(
        long total,
        long active,
        long suspended,
        long closed,
        List<SignupPoint> signupTrend) {

    public record SignupPoint(String date, long count) {
    }
}
