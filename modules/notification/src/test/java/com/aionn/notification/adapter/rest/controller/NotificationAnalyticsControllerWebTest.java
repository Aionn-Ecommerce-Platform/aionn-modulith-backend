package com.aionn.notification.adapter.rest.controller;

import com.aionn.notification.adapter.rest.exception.NotificationExceptionHandler;
import com.aionn.notification.adapter.rest.mapper.analytics.NotificationAnalyticsDtoMapper;
import com.aionn.notification.application.dto.analytics.result.AnalyticsResult;
import com.aionn.notification.application.port.in.analytics.GetCampaignAnalyticsInputPort;
import com.aionn.platform.infrastructure.config.JacksonMapperFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class NotificationAnalyticsControllerWebTest {

    private static final Instant NOW = Instant.parse("2026-07-01T10:00:00Z");

    @Mock
    private GetCampaignAnalyticsInputPort getCampaignAnalyticsInputPort;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        NotificationAnalyticsController controller = new NotificationAnalyticsController(
                getCampaignAnalyticsInputPort,
                Mappers.getMapper(NotificationAnalyticsDtoMapper.class));

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new NotificationExceptionHandler())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(
                        JacksonMapperFactory.create()))
                .build();
    }

    @Test
    void analyticsReturnsCampaignReport() throws Exception {
        when(getCampaignAnalyticsInputPort.execute("camp-1"))
                .thenReturn(new AnalyticsResult("ana-1", "camp-1", 10, 4, 1, NOW));

        mockMvc.perform(get("/api/v1/notifications/analytics").param("campaignId", "camp-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sentCount").value(10))
                .andExpect(jsonPath("$.data.readCount").value(4))
                .andExpect(jsonPath("$.message").value("Analytics generated"));
    }

    @Test
    void analyticsRequiresCampaignId() throws Exception {
        mockMvc.perform(get("/api/v1/notifications/analytics"))
                .andExpect(status().isBadRequest());
    }
}
