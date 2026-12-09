package com.aionn.notification.infrastructure.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "notification.rate-limit")
public record NotificationRateLimitProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("60") int emailPerMinute,
        @DefaultValue("60") int smsPerMinute,
        @DefaultValue("60") int pushPerMinute,
        @DefaultValue("60") int inAppPerMinute) {
}
