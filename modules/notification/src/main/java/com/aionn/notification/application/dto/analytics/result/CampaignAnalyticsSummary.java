package com.aionn.notification.application.dto.analytics.result;

public record CampaignAnalyticsSummary(
        String campaignId,
        int sentCount,
        int readCount,
        int failedCount,
        int totalCount) {
}
