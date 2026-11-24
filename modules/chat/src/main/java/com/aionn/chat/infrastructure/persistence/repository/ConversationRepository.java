package com.aionn.chat.infrastructure.persistence.repository;

import com.aionn.chat.infrastructure.persistence.entity.ConversationEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ConversationRepository extends JpaRepository<ConversationEntity, String> {

    Optional<ConversationEntity> findByBuyerIdAndMerchantId(String buyerId, String merchantId);

    @Query(value = """
            SELECT * FROM chat_conversations c
             WHERE (c.buyer_id = :userId OR (:merchantId IS NOT NULL AND c.merchant_id = :merchantId))
               AND (:search IS NULL
                    OR c.last_message_preview ILIKE CONCAT('%', :search, '%')
                    OR c.participants::text ILIKE CONCAT('%', :search, '%'))
             ORDER BY c.last_message_at DESC NULLS LAST, c.created_at DESC
            """, nativeQuery = true)
    List<ConversationEntity> findByParticipant(@Param("userId") String userId,
            @Param("merchantId") String merchantId,
            @Param("search") String search,
            Pageable pageable);
}

