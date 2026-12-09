package com.aionn.notification.adapter.rest.mapper.analytics;

import com.aionn.notification.adapter.rest.dto.analytics.response.CampaignAnalyticsResponse;
import com.aionn.notification.adapter.rest.dto.analytics.response.CampaignAnalyticsSummaryResponse;
import com.aionn.notification.application.dto.analytics.result.AnalyticsResult;
import com.aionn.notification.application.dto.analytics.result.CampaignAnalyticsSummary;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface NotificationAnalyticsDtoMapper {

    CampaignAnalyticsResponse toResponse(AnalyticsResult result);

    CampaignAnalyticsSummaryResponse toSummaryResponse(CampaignAnalyticsSummary summary);

    List<CampaignAnalyticsSummaryResponse> toSummaryResponses(List<CampaignAnalyticsSummary> summaries);
}
