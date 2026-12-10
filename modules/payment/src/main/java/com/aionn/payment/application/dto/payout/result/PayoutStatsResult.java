package com.aionn.payment.application.dto.payout.result;

public record PayoutStatsResult(
        long total,
        long pending,
        long processing,
        long completed,
        long failed) {
}
