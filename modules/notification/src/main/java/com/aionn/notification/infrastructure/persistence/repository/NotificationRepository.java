package com.aionn.notification.infrastructure.persistence.repository;

import com.aionn.notification.infrastructure.persistence.entity.NotificationEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface NotificationRepository extends JpaRepository<NotificationEntity, String> {

    List<NotificationEntity> findByUserIdAndStatusNotOrderByCreatedAtDesc(
            String userId, String excludedStatus, Pageable pageable);

    List<NotificationEntity> findByUserIdAndChannelAndStatusNotOrderByCreatedAtDesc(
            String userId, String channel, String excludedStatus, Pageable pageable);

    long countByUserIdAndChannelAndStatusNot(String userId, String channel, String excludedStatus);

    @Query("""
        SELECT COUNT(n) FROM NotificationEntity n
         WHERE n.userId = :userId
           AND n.channel = 'IN_APP'
           AND n.status NOT IN ('DELETED', 'READ')
        """)
    long countUnreadInApp(String userId);

    @Query("""
            SELECT n FROM NotificationEntity n
              WHERE n.status = 'PENDING' AND n.retryCount < :maxRetry
                AND n.channel IN :channels
            ORDER BY n.createdAt ASC
            """)
    List<NotificationEntity> findRetryable(@Param("maxRetry") int maxRetry,
            @Param("channels") List<String> channels, Pageable pageable);

    long countByCampaignIdAndStatus(String campaignId, String status);

    interface CampaignCountProjection {
        String getCampaignId();

        Long getSentCount();

        Long getReadCount();

        Long getFailedCount();

        Long getTotalCount();
    }

    @Query("""
            SELECT n.campaignId AS campaignId,
                   SUM(CASE WHEN n.status = 'SENT' THEN 1 ELSE 0 END) AS sentCount,
                   SUM(CASE WHEN n.status = 'READ' THEN 1 ELSE 0 END) AS readCount,
                   SUM(CASE WHEN n.status = 'FAILED' THEN 1 ELSE 0 END) AS failedCount,
                   COUNT(n) AS totalCount
              FROM NotificationEntity n
             WHERE n.campaignId IS NOT NULL
             GROUP BY n.campaignId
             ORDER BY COUNT(n) DESC
            """)
    List<CampaignCountProjection> findCampaignCounts();

    @Query("""
            SELECT n FROM NotificationEntity n
             WHERE n.userId = :userId
               AND n.dedupeKey = :dedupeKey
               AND n.channel = 'IN_APP'
               AND n.status <> 'DELETED'
             ORDER BY n.createdAt DESC
            """)
    List<NotificationEntity> findReusableChat(@Param("userId") String userId,
            @Param("dedupeKey") String dedupeKey, Pageable pageable);
}

