package com.aionn.notification.application.port.in.analytics;

import com.aionn.notification.application.dto.analytics.result.AnalyticsResult;
import com.aionn.notification.application.dto.analytics.result.CampaignAnalyticsSummary;

import java.util.List;

public interface GetCampaignAnalyticsInputPort {
    AnalyticsResult execute(String campaignId);

    List<CampaignAnalyticsSummary> summaries();
}