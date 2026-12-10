package com.aionn.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("prod")
public class MetricsConfigurationValidator {

    @Value("${metrics.scrape-token:}")
    private String scrapeToken;

    @PostConstruct
    void validate() {
        if (scrapeToken == null || scrapeToken.isBlank()) {
            throw new IllegalStateException("METRICS_SCRAPE_TOKEN is required in production");
        }
    }
}
