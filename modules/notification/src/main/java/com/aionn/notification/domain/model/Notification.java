package com.aionn.notification.domain.model;

import com.aionn.sharedkernel.domain.Guard;
import com.aionn.sharedkernel.domain.model.AggregateRoot;
import com.aionn.notification.domain.event.NotificationEvents;
import com.aionn.notification.domain.exception.NotificationErrorCode;
import com.aionn.notification.domain.exception.NotificationException;
import com.aionn.notification.domain.valueobject.NotificationCategory;
import com.aionn.notification.domain.valueobject.NotificationChannel;
import com.aionn.notification.domain.valueobject.NotificationPriority;
import com.aionn.notification.domain.valueobject.NotificationStatus;
import lombok.Getter;

import java.time.Clock;
import java.time.Instant;

@Getter
public class Notification extends AggregateRoot {

    public static final int MAX_RETRY = 3;

    private final String notiId;
    private final String userId;
    private final String templateId;
    private final NotificationChannel channel;
    private final NotificationCategory category;
    private final NotificationPriority priority;
    private String subject;
    private String content;
    private final String campaignId;
    private final String dedupeKey;
    private NotificationStatus status;
    private int retryCount;
    private String lastFailureReason;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant sentAt;
    private Instant readAt;
    private Instant deletedAt;

    public Notification(
            String notiId,
            String userId,
            String templateId,
            NotificationChannel channel,
            NotificationCategory category,
            NotificationPriority priority,
            String subject,
            String content,
            String campaignId,
            String dedupeKey,
            NotificationStatus status,
            int retryCount,
            String lastFailureReason,
            Instant createdAt,
            Instant updatedAt,
            Instant sentAt,
            Instant readAt,
            Instant deletedAt) {
        this.notiId = notiId;
        this.userId = userId;
        this.templateId = templateId;
        this.channel = channel;
        this.category = category;
        this.priority = priority;
        this.subject = subject;
        this.content = content;
        this.campaignId = campaignId;
        this.dedupeKey = dedupeKey;
        this.status = status;
        this.retryCount = retryCount;
        this.lastFailureReason = lastFailureReason;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.sentAt = sentAt;
        this.readAt = readAt;
        this.deletedAt = deletedAt;
    }

    public static Notification create(
            String notiId,
            String userId,
            String templateId,
            NotificationChannel channel,
            NotificationCategory category,
            String subject,
            String content,
            String campaignId,
            Clock clock) {
        return create(notiId, userId, templateId, channel, category, subject, content,
                campaignId, null, clock);
    }

    public static Notification create(
            String notiId,
            String userId,
            String templateId,
            NotificationChannel channel,
            NotificationCategory category,
            String subject,
            String content,
            String campaignId,
            String dedupeKey,
            Clock clock) {
        Instant now = clock.instant();
        return new Notification(notiId, userId, templateId, channel, category,
                NotificationPriority.forCategory(category), subject, content, campaignId,
                dedupeKey, NotificationStatus.PENDING, 0, null, now, now, null, null, null);
    }

    public void ensureOwnedBy(String userId) {
        Guard.require(this.userId.equals(userId),
                () -> new NotificationException(NotificationErrorCode.NOTIFICATION_FORBIDDEN));
    }

    public void markSent(Clock clock) {
        if (status == NotificationStatus.SENT || status == NotificationStatus.READ) {
            return;
        }
        ensureTransition(NotificationStatus.SENT);
        Instant now = clock.instant();
        this.status = NotificationStatus.SENT;
        this.sentAt = now;
        this.updatedAt = now;
        registerEvent(new NotificationEvents.NotificationSent(notiId, userId, channel.name(), content, now));
    }

    public void markFailed(String reason, Clock clock) {
        if (status == NotificationStatus.SENT || status == NotificationStatus.READ
                || status == NotificationStatus.DELETED) {
            return;
        }
        this.retryCount++;
        this.lastFailureReason = reason;
        Instant now = clock.instant();
        this.updatedAt = now;
        if (retryCount >= MAX_RETRY) {
            ensureTransition(NotificationStatus.FAILED);
            this.status = NotificationStatus.FAILED;
        }
        registerEvent(new NotificationEvents.NotificationFailed(notiId, reason, retryCount, now));
    }

    public boolean canRetry() {
        return status == NotificationStatus.PENDING && retryCount < MAX_RETRY;
    }

    public void markDeliveryUnknown(String reason, Clock clock) {
        if (status == NotificationStatus.FAILED) {
            return;
        }
        ensureTransition(NotificationStatus.FAILED);
        retryCount++;
        lastFailureReason = "DELIVERY_OUTCOME_UNKNOWN:" + reason;
        status = NotificationStatus.FAILED;
        updatedAt = clock.instant();
    }

    public void markRead(Clock clock) {
        if (status == NotificationStatus.READ && readAt != null)
            return;
        ensureTransition(NotificationStatus.READ);
        Instant now = clock.instant();
        this.status = NotificationStatus.READ;
        this.readAt = now;
        this.updatedAt = now;
        registerEvent(new NotificationEvents.NotificationRead(notiId, userId, readAt, now));
    }

    /**
     * Reuses an existing in-app chat notification for a conversation: replaces the
     * preview with the newest message, marks it unread again and bumps its ordering
     * timestamp so the single notification moves back to the top of the inbox.
     */
    public void refreshChat(String subject, String content, Clock clock) {
        Instant now = clock.instant();
        this.subject = subject;
        this.content = content;
        this.status = NotificationStatus.SENT;
        this.retryCount = 0;
        this.lastFailureReason = null;
        this.sentAt = now;
        this.readAt = null;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void softDelete(Clock clock) {
        if (status == NotificationStatus.DELETED)
            return;
        ensureTransition(NotificationStatus.DELETED);
        Instant now = clock.instant();
        this.status = NotificationStatus.DELETED;
        this.deletedAt = now;
        this.updatedAt = now;
        registerEvent(new NotificationEvents.NotificationDeleted(notiId, userId, deletedAt, now));
    }

    private void ensureTransition(NotificationStatus next) {
        Guard.require(status.canTransitionTo(next),
                () -> new NotificationException(NotificationErrorCode.NOTIFICATION_INVALID_STATE,
                        "Cannot transition notification from " + status + " to " + next));
    }

    @Override
    protected String aggregateId() {
        return notiId;
    }
}
