package com.aionn.notification.application.policy;

import com.aionn.notification.domain.valueobject.NotificationChannel;

public interface NotificationRateLimitPolicy {

    boolean enabled();

    int limitPerMinute(NotificationChannel channel);
}
