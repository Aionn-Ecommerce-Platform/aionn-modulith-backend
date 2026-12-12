package com.aionn.notification.infrastructure.policy;

import com.aionn.notification.application.policy.NotificationChannelPolicy;
import com.aionn.notification.domain.valueobject.NotificationChannel;
import com.aionn.notification.infrastructure.config.properties.NotificationChannelProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SpringNotificationChannelPolicy implements NotificationChannelPolicy {

    private final NotificationChannelProperties properties;

    @Override
    public boolean isEnabled(NotificationChannel channel) {
        return properties.isEnabled(channel);
    }
}
