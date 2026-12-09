package com.aionn.identity.domain.model;

import com.aionn.identity.domain.valueobject.FeedbackCategory;
import com.aionn.identity.domain.valueobject.FeedbackStatus;

import java.time.Instant;

public class Feedback {

    private final String feedbackId;
    private final String userId;
    private final FeedbackCategory category;
    private final String subject;
    private final String content;
    private final Short rating;
    private final String contactEmail;
    private final String contactPhone;
    private FeedbackStatus status;
    private String handledBy;
    private Instant handledAt;
    private String adminReply;
    private final Instant createdAt;
    private Instant updatedAt;

    public Feedback(
            String feedbackId,
            String userId,
            FeedbackCategory category,
            String subject,
            String content,
            Short rating,
            String contactEmail,
            String contactPhone,
            FeedbackStatus status,
            String handledBy,
            Instant handledAt,
            String adminReply,
            Instant createdAt,
            Instant updatedAt) {
        this.feedbackId = feedbackId;
        this.userId = userId;
        this.category = category;
        this.subject = subject;
        this.content = content;
        this.rating = rating;
        this.contactEmail = contactEmail;
        this.contactPhone = contactPhone;
        this.status = status;
        this.handledBy = handledBy;
        this.handledAt = handledAt;
        this.adminReply = adminReply;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static Feedback createNew(
            String feedbackId,
            String userId,
            FeedbackCategory category,
            String subject,
            String content,
            Integer rating,
            String contactEmail,
            String contactPhone) {
        return new Feedback(
                feedbackId,
                userId,
                category,
                subject,
                content,
                rating == null ? null : rating.shortValue(),
                contactEmail,
                contactPhone,
                FeedbackStatus.OPEN,
                null,
                null,
                null,
                null,
                null);
    }

    public void reply(String adminId, String reply, FeedbackStatus newStatus, Instant handledAt) {
        if (this.status == FeedbackStatus.CLOSED) {
            throw new IllegalStateException("Closed feedback cannot be modified");
        }
        FeedbackStatus targetStatus = newStatus != null
                ? newStatus
                : (this.status == FeedbackStatus.OPEN ? FeedbackStatus.IN_REVIEW : this.status);
        requireTransition(targetStatus);
        this.adminReply = reply;
        this.handledBy = adminId;
        this.handledAt = handledAt;
        this.status = targetStatus;
    }

    public void changeStatus(String adminId, FeedbackStatus newStatus, Instant handledAt) {
        requireTransition(newStatus);
        this.status = newStatus;
        this.handledBy = adminId;
        this.handledAt = handledAt;
    }

    private void requireTransition(FeedbackStatus newStatus) {
        if (!this.status.canTransitionTo(newStatus)) {
            throw new IllegalStateException(
                    "Feedback cannot transition from " + this.status + " to " + newStatus);
        }
    }

    public String getFeedbackId() {
        return feedbackId;
    }

    public String getUserId() {
        return userId;
    }

    public FeedbackCategory getCategory() {
        return category;
    }

    public String getSubject() {
        return subject;
    }

    public String getContent() {
        return content;
    }

    public Short getRating() {
        return rating;
    }

    public String getContactEmail() {
        return contactEmail;
    }

    public String getContactPhone() {
        return contactPhone;
    }

    public FeedbackStatus getStatus() {
        return status;
    }

    public String getHandledBy() {
        return handledBy;
    }

    public Instant getHandledAt() {
        return handledAt;
    }

    public String getAdminReply() {
        return adminReply;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
