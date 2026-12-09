package com.aionn.chat.infrastructure.persistence.adapter.conversation;

import com.aionn.chat.application.port.out.ConversationPersistencePort;
import com.aionn.chat.domain.model.Conversation;
import com.aionn.chat.infrastructure.persistence.entity.ConversationEntity;
import com.aionn.chat.infrastructure.persistence.mapper.ConversationDomainMapper;
import com.aionn.chat.infrastructure.persistence.repository.ConversationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ConversationPersistenceAdapter implements ConversationPersistencePort {

    private final ConversationRepository jpa;
    private final ConversationDomainMapper mapper;

    @Override
    public Conversation save(Conversation conversation) {
        ConversationEntity existing = jpa.findById(conversation.getConversationId()).orElse(null);
        return mapper.toDomain(jpa.save(mapper.toEntity(conversation, existing)));
    }

    @Override
    public Optional<Conversation> findById(String conversationId) {
        return jpa.findById(conversationId).map(mapper::toDomain);
    }

    @Override
    public Optional<Conversation> findByBuyerAndMerchant(String buyerId, String merchantId) {
        return jpa.findByBuyerIdAndMerchantId(buyerId, merchantId).map(mapper::toDomain);
    }

    @Override
    public List<Conversation> findByParticipant(String userId, String merchantId, boolean includeArchived,
            String search, int limit) {
        return jpa.findByParticipant(userId, merchantId, search, PageRequest.of(0, Math.max(1, limit))).stream()
                .map(mapper::toDomain)
                .filter(conversation -> includeArchived
                        || (!conversation.isArchivedBy(userId)
                                && (merchantId == null || !conversation.isArchivedBy(merchantId))))
                .toList();
    }

    @Override
    public List<Conversation> findByBuyer(String userId, boolean includeArchived, String search, int limit) {
        return jpa.findByBuyer(userId, search, PageRequest.of(0, Math.max(1, limit))).stream()
                .map(mapper::toDomain)
                .filter(conversation -> includeArchived || !conversation.isArchivedBy(userId))
                .toList();
    }

    @Override
    public List<Conversation> findByMerchant(String merchantId, String ownerId, boolean includeArchived,
            String search, int limit) {
        return jpa.findByMerchant(merchantId, search, PageRequest.of(0, Math.max(1, limit))).stream()
                .map(mapper::toDomain)
                .filter(conversation -> includeArchived
                        || (!conversation.isArchivedBy(ownerId) && !conversation.isArchivedBy(merchantId)))
                .toList();
    }

    @Override
    public List<Conversation> findAllForAdmin(String search, int page, int size) {
        return jpa.findAllForAdmin(search, PageRequest.of(Math.max(0, page), Math.max(1, size))).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countAllForAdmin(String search) {
        return jpa.countAllForAdmin(search);
    }
}

