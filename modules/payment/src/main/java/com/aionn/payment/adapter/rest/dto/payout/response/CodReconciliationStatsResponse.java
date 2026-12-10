package com.aionn.payment.adapter.rest.dto.payout.response;

public record CodReconciliationStatsResponse(
        long total,
        long pending,
        long remitted,
        long mismatch) {
}
