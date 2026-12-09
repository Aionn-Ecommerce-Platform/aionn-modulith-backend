package com.aionn.notification.adapter.rest.mapper.notification;

import com.aionn.notification.adapter.rest.dto.notification.request.SendCustomNotificationRequest;
import com.aionn.notification.adapter.rest.dto.notification.request.SendNotificationRequest;
import com.aionn.notification.adapter.rest.dto.notification.response.NotificationResponse;
import com.aionn.notification.application.dto.notification.command.NotificationCommands;
import com.aionn.notification.application.dto.notification.result.NotificationResult;
import com.aionn.notification.domain.valueobject.NotificationCategory;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface NotificationDtoMapper {

    NotificationResponse toResponse(NotificationResult result);

    List<NotificationResponse> toResponses(List<NotificationResult> results);

    default NotificationCommands.SendByEvent toSendByEventCommand(SendNotificationRequest request) {
        return new NotificationCommands.SendByEvent(request.userId(), request.eventType(),
                request.category(), request.channels(), request.locale(),
                request.campaignId(), request.context());
    }

    default NotificationCommands.MarkRead toMarkReadCommand(String userId, String notiId) {
        return new NotificationCommands.MarkRead(userId, notiId);
    }

    default NotificationCommands.SendCustom toSendCustomCommand(SendCustomNotificationRequest request) {
        return new NotificationCommands.SendCustom(request.userId(), request.title(), request.content(),
                request.category() == null ? NotificationCategory.SYSTEM : request.category(),
                request.channels(), request.campaignId());
    }

    default NotificationCommands.MarkDeleted toMarkDeletedCommand(String userId, String notiId) {
        return new NotificationCommands.MarkDeleted(userId, notiId);
    }
}
