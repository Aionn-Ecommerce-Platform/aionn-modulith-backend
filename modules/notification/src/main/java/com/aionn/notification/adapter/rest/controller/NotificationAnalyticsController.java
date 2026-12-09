package com.aionn.notification.adapter.rest.controller;

import com.aionn.notification.adapter.rest.dto.analytics.response.CampaignAnalyticsResponse;
import com.aionn.notification.adapter.rest.dto.analytics.response.CampaignAnalyticsSummaryResponse;
import com.aionn.notification.adapter.rest.mapper.analytics.NotificationAnalyticsDtoMapper;
import com.aionn.notification.application.port.in.analytics.GetCampaignAnalyticsInputPort;
import com.aionn.platform.web.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/notifications/analytics")
@RequiredArgsConstructor
@Tag(name = "Notification - Admin", description = "Notification analytics")
public class NotificationAnalyticsController {

    private final GetCampaignAnalyticsInputPort getCampaignAnalyticsInputPort;
    private final NotificationAnalyticsDtoMapper dtoMapper;

    @GetMapping("/campaigns")
    @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
    @Operation(summary = "Campaigns with notification analytics")
    public ResponseEntity<ApiResponse<List<CampaignAnalyticsSummaryResponse>>> campaigns() {
        List<CampaignAnalyticsSummaryResponse> rows = dtoMapper.toSummaryResponses(
                getCampaignAnalyticsInputPort.summaries());
        return ResponseEntity.ok(ApiResponse.success(rows, "Analytics campaigns fetched"));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
    @Operation(summary = "Campaign analytics")
    public ResponseEntity<ApiResponse<CampaignAnalyticsResponse>> analytics(@RequestParam String campaignId) {
        return ResponseEntity.ok(ApiResponse.success(
                dtoMapper.toResponse(getCampaignAnalyticsInputPort.execute(campaignId)),
                "Analytics generated"));
    }
}
