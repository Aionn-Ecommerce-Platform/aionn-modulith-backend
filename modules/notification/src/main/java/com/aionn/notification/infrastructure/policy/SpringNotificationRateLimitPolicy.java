package com.aionn.notification.infrastructure.policy;

import com.aionn.notification.application.policy.NotificationRateLimitPolicy;
import com.aionn.notification.domain.valueobject.NotificationChannel;
import com.aionn.notification.infrastructure.config.properties.NotificationRateLimitProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SpringNotificationRateLimitPolicy implements NotificationRateLimitPolicy {

    private final NotificationRateLimitProperties properties;

    @Override
    public boolean enabled() {
        return properties.enabled();
    }

    @Override
    public int limitPerMinute(NotificationChannel channel) {
        return switch (channel) {
            case EMAIL -> properties.emailPerMinute();
            case SMS -> properties.smsPerMinute();
            case PUSH -> properties.pushPerMinute();
            case IN_APP -> properties.inAppPerMinute();
        };
    }
}
