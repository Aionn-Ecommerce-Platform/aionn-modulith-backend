package com.aionn.platform.infrastructure.web.observability;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Token required by the Prometheus/metrics scrape endpoints.
 */
@ConfigurationProperties(prefix = "metrics")
public record MetricsProperties(
        @DefaultValue("") String scrapeToken) {
}
