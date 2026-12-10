package com.aionn.notification.application.usecase.notification;

import com.aionn.notification.application.port.in.notification.GetUnreadNotificationCountQueryPort;
import com.aionn.notification.application.service.NotificationDispatchService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetUnreadNotificationCountUseCase implements GetUnreadNotificationCountQueryPort {

    private final NotificationDispatchService notificationDispatchService;

    @Override
    @Transactional(readOnly = true)
    public long execute(String userId) {
        return notificationDispatchService.unreadCount(userId);
    }
}
