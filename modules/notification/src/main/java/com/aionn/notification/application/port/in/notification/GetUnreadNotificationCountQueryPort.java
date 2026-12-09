package com.aionn.notification.application.port.in.notification;

public interface GetUnreadNotificationCountQueryPort {

    long execute(String userId);
}
