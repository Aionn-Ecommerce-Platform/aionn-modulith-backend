package com.aionn.notification.adapter.rest.dto.analytics.response;

public record CampaignAnalyticsSummaryResponse(
        String campaignId,
        int sentCount,
        int readCount,
        int failedCount,
        int totalCount) {
}
