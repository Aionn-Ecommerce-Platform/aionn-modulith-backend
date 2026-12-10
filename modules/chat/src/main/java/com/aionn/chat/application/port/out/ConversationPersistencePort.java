package com.aionn.chat.application.port.out;

import com.aionn.chat.domain.model.Conversation;

import java.util.List;
import java.util.Optional;

public interface ConversationPersistencePort {

    Conversation save(Conversation conversation);

    Optional<Conversation> findById(String conversationId);

    Optional<Conversation> findByBuyerAndMerchant(String buyerId, String merchantId);

    List<Conversation> findByParticipant(String userId, String merchantId, boolean includeArchived,
            String search, int limit);

    List<Conversation> findByBuyer(String userId, boolean includeArchived, String search, int limit);

    List<Conversation> findByMerchant(String merchantId, String ownerId, boolean includeArchived,
            String search, int limit);

    List<Conversation> findAllForAdmin(String search, int page, int size);

    long countAllForAdmin(String search);
}
