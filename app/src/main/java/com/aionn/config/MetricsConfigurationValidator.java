package com.aionn.config;

import com.aionn.platform.infrastructure.web.observability.MetricsProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("prod")
@RequiredArgsConstructor
public class MetricsConfigurationValidator {

    private final MetricsProperties metricsProperties;

    @PostConstruct
    void validate() {
        String scrapeToken = metricsProperties.scrapeToken();
        if (scrapeToken == null || scrapeToken.isBlank()) {
            throw new IllegalStateException("METRICS_SCRAPE_TOKEN is required in production");
        }
    }
}
