package com.aionn.notification.infrastructure.persistence.adapter.notification;

import com.aionn.notification.application.port.out.NotificationPersistencePort;
import com.aionn.notification.application.dto.analytics.result.CampaignAnalyticsSummary;
import com.aionn.notification.domain.model.Notification;
import com.aionn.notification.domain.valueobject.NotificationChannel;
import com.aionn.notification.infrastructure.persistence.entity.NotificationEntity;
import com.aionn.notification.infrastructure.persistence.mapper.NotificationDomainMapper;
import com.aionn.notification.infrastructure.persistence.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class NotificationPersistenceAdapter implements NotificationPersistencePort {

    private final NotificationRepository jpa;
    private final NotificationDomainMapper mapper;

    @Override
    public Notification save(Notification notification) {
        NotificationEntity existing = jpa.findById(notification.getNotiId()).orElse(null);
        // Delivery attempts use JDBC in the same transaction, which does not flush pending JPA inserts.
        // Flush the parent row before returning so its foreign key is visible without an early commit.
        return mapper.toDomain(jpa.saveAndFlush(mapper.toEntity(notification, existing)));
    }

    @Override
    public Optional<Notification> findById(String notiId) {
        return jpa.findById(notiId).map(mapper::toDomain);
    }

    @Override
    public Optional<Notification> findReusableChat(String userId, String dedupeKey) {
        return jpa.findReusableChat(userId, dedupeKey, PageRequest.of(0, 1)).stream()
                .findFirst()
                .map(mapper::toDomain);
    }

    @Override
    public List<Notification> findByUser(String userId, int limit) {
        return jpa.findByUserIdAndChannelAndStatusNotOrderByCreatedAtDesc(userId, "IN_APP", "DELETED",
                PageRequest.of(0, Math.max(1, limit))).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Notification> findByUser(String userId, int page, int limit) {
        return jpa.findByUserIdAndChannelAndStatusNotOrderByCreatedAtDesc(userId, "IN_APP", "DELETED",
                PageRequest.of(Math.max(0, page), Math.max(1, limit))).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByUser(String userId) {
        return jpa.countByUserIdAndChannelAndStatusNot(userId, "IN_APP", "DELETED");
    }

    @Override
    public long countUnreadByUser(String userId) {
        return jpa.countUnreadInApp(userId);
    }

    @Override
    public List<Notification> findRetryable(int limit, List<NotificationChannel> channels) {
        if (channels == null || channels.isEmpty()) {
            return List.of();
        }
        List<String> channelNames = channels.stream().map(Enum::name).toList();
        return jpa.findRetryable(Notification.MAX_RETRY, channelNames,
                PageRequest.of(0, Math.max(1, limit))).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByCampaignAndStatus(String campaignId, String status) {
        return jpa.countByCampaignIdAndStatus(campaignId, status);
    }

    @Override
    public List<CampaignAnalyticsSummary> findCampaignSummaries() {
        return jpa.findCampaignCounts().stream()
                .map(row -> new CampaignAnalyticsSummary(
                        row.getCampaignId(),
                        row.getSentCount() == null ? 0 : row.getSentCount().intValue(),
                        row.getReadCount() == null ? 0 : row.getReadCount().intValue(),
                        row.getFailedCount() == null ? 0 : row.getFailedCount().intValue(),
                        row.getTotalCount() == null ? 0 : row.getTotalCount().intValue()))
                .toList();
    }
}

