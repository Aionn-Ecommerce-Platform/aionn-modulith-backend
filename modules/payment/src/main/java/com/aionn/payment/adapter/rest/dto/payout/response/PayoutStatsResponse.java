package com.aionn.payment.adapter.rest.dto.payout.response;

public record PayoutStatsResponse(
        long total,
        long pending,
        long processing,
        long completed,
        long failed) {
}
