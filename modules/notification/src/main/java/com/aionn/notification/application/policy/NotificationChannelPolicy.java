package com.aionn.notification.application.policy;

import com.aionn.notification.domain.valueobject.NotificationChannel;

public interface NotificationChannelPolicy {

    boolean isEnabled(NotificationChannel channel);
}
