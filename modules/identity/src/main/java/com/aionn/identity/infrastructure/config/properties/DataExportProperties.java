package com.aionn.identity.infrastructure.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;










@ConfigurationProperties(prefix = "identity.data-export")
public record DataExportProperties(
        @DefaultValue("10") int batchSize,
        @DefaultValue("5000") String delayMs) {
}
