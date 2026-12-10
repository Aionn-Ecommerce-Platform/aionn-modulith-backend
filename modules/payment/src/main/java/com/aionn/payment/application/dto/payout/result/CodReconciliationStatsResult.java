package com.aionn.payment.application.dto.payout.result;

public record CodReconciliationStatsResult(
        long total,
        long pending,
        long remitted,
        long mismatch) {
}
