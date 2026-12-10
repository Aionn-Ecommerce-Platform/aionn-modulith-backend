package com.aionn.notification.application.port.in.notification;

import com.aionn.notification.application.dto.notification.command.NotificationCommands;
import com.aionn.notification.application.dto.notification.result.NotificationResult;

import java.util.List;

public interface SendCustomNotificationInputPort {
    List<NotificationResult> execute(NotificationCommands.SendCustom command);
}
