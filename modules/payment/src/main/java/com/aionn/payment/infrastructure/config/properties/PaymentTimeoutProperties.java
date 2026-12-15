package com.aionn.payment.infrastructure.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "payment.timeout")
public record PaymentTimeoutProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("15") int timeoutMinutes,
        @DefaultValue("60000") long delayMs,
        @DefaultValue("100") int batchSize) {
}
