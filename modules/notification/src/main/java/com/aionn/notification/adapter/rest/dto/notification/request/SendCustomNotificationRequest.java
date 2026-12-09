package com.aionn.notification.adapter.rest.dto.notification.request;

import com.aionn.notification.domain.valueobject.NotificationCategory;
import com.aionn.notification.domain.valueobject.NotificationChannel;
import jakarta.validation.constraints.NotBlank;

import java.util.List;

public record SendCustomNotificationRequest(
        @NotBlank String userId,
        @NotBlank String title,
        @NotBlank String content,
        NotificationCategory category,
        List<NotificationChannel> channels,
        String campaignId) {
}
