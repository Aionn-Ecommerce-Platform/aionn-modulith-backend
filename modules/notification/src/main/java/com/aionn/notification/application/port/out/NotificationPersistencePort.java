package com.aionn.notification.application.port.out;

import com.aionn.notification.domain.model.Notification;
import com.aionn.notification.domain.valueobject.NotificationChannel;
import com.aionn.notification.application.dto.analytics.result.CampaignAnalyticsSummary;

import java.util.List;
import java.util.Optional;

public interface NotificationPersistencePort {

    Notification save(Notification notification);

    Optional<Notification> findById(String notiId);

    Optional<Notification> findReusableChat(String userId, String dedupeKey);

    List<Notification> findByUser(String userId, int limit);

    List<Notification> findByUser(String userId, int page, int limit);

    long countByUser(String userId);

    long countUnreadByUser(String userId);

List<Notification> findRetryable(int limit, List<NotificationChannel> channels);

long countByCampaignAndStatus(String campaignId, String status);

List<CampaignAnalyticsSummary> findCampaignSummaries();
}

