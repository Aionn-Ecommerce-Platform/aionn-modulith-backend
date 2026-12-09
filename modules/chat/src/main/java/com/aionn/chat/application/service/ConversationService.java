package com.aionn.chat.application.service;

import com.aionn.chat.application.dto.common.PageResult;
import com.aionn.chat.application.dto.conversation.command.ConversationCommands;
import com.aionn.chat.application.dto.conversation.result.ConversationResult;
import com.aionn.chat.application.mapper.ChatResultMapper;
import com.aionn.chat.application.policy.ChatConversationPolicy;
import com.aionn.chat.application.port.out.ConversationPersistencePort;
import com.aionn.chat.application.port.out.MessagePersistencePort;
import com.aionn.chat.domain.exception.ChatErrorCode;
import com.aionn.chat.domain.exception.ChatException;
import com.aionn.chat.domain.model.Conversation;
import com.aionn.chat.domain.valueobject.ConversationScope;
import com.aionn.contracts.port.catalog.MerchantQueryPort;
import com.aionn.contracts.port.identity.SupportAgentQueryPort;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.sharedkernel.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Transactional
public class ConversationService {

    private final ConversationPersistencePort conversationPersistencePort;
    private final MessagePersistencePort messagePersistencePort;
    private final MerchantQueryPort merchantQueryPort;
    private final SupportAgentQueryPort supportAgentQueryPort;
    private final ChatResultMapper mapper;
    private final EventPublisher eventPublisher;
    private final ChatParticipantResolver participantResolver;
    private final ChatConversationPolicy conversationPolicy;
    private final Clock clock;

    public record ReadReceipt(ConversationResult conversation, String conversationId,
            String participantId, Instant readAt) {
    }

    public ConversationResult startOrGet(ConversationCommands.StartConversation command) {
        Optional<Conversation> existing = conversationPersistencePort
                .findByBuyerAndMerchant(command.buyerId(), command.merchantId());
        if (existing.isPresent()) {
            return toResult(existing.get(), command.startedBy());
        }
        requireMerchant(command.merchantId());
        Conversation conversation = Conversation.start(IdGenerator.ulid(),
                command.buyerId(), command.buyerDisplayName(), command.buyerAvatarUrl(),
                command.merchantId(), command.merchantDisplayName(), command.merchantAvatarUrl(),
                command.startedBy(), clock);
        Conversation saved = conversationPersistencePort.save(conversation);
        eventPublisher.publish(conversation.pullEvents());
        return toResult(saved, command.startedBy());
    }

    public ConversationResult startOrGetSupport(ConversationCommands.StartSupportConversation command) {
        Optional<Conversation> existing = conversationPersistencePort
                .findByBuyerAndMerchant(command.buyerId(), Conversation.SUPPORT_PEER_ID);
        if (existing.isPresent()) {
            return toResult(existing.get(), command.startedBy());
        }
        Conversation conversation = Conversation.startSupport(IdGenerator.ulid(),
                command.buyerId(), command.buyerDisplayName(), command.buyerAvatarUrl(),
                command.startedBy(), clock);
        for (SupportAgentQueryPort.SupportAgent agent : supportAgentQueryPort.findActiveSupportAgents()) {
            conversation.joinSupport(agent.userId(), agent.displayName(), agent.avatarUrl(), clock);
        }
        Conversation saved = conversationPersistencePort.save(conversation);
        eventPublisher.publish(conversation.pullEvents());
        return toResult(saved, command.startedBy());
    }

    private void requireMerchant(String merchantId) {
        if (merchantId == null || merchantId.isBlank()
                || merchantQueryPort.findOwnerIdByMerchantId(merchantId).isEmpty()) {
            throw new ChatException(ChatErrorCode.INVALID_ARGUMENT, "Unknown merchant: " + merchantId);
        }
    }

    public ReadReceipt markRead(ConversationCommands.MarkRead command) {
        Conversation conversation = required(command.conversationId());
        String participantId = participantResolver.resolve(command.userId(), conversation);
        conversation.markRead(participantId, clock);
        Conversation saved = conversationPersistencePort.save(conversation);
        eventPublisher.publish(conversation.pullEvents());
        return new ReadReceipt(toResult(saved, participantId), conversation.getConversationId(),
                participantId, clock.instant());
    }

    public ConversationResult archive(ConversationCommands.Archive command) {
        Conversation conversation = required(command.conversationId());
        String participantId = participantResolver.resolve(command.userId(), conversation);
        conversation.archive(participantId, clock);
        return toResult(conversationPersistencePort.save(conversation), participantId);
    }

    public ConversationResult unarchive(ConversationCommands.Unarchive command) {
        Conversation conversation = required(command.conversationId());
        String participantId = participantResolver.resolve(command.userId(), conversation);
        conversation.unarchive(participantId, clock);
        return toResult(conversationPersistencePort.save(conversation), participantId);
    }

    public ConversationResult joinSupport(ConversationCommands.JoinSupport command) {
        Conversation conversation = required(command.conversationId());
        conversation.joinSupport(command.supportUserId(), command.displayName(),
                command.avatarUrl(), clock);
        return toResult(conversationPersistencePort.save(conversation), command.supportUserId());
    }

    @Transactional(readOnly = true)
    public ConversationResult getForUser(String userId, String conversationId) {
        Conversation conversation = required(conversationId);
        String participantId = participantResolver.resolve(userId, conversation);
        conversation.requireParticipant(participantId);
        return toResult(conversation, participantId);
    }

    @Transactional(readOnly = true)
    public List<ConversationResult> listForUser(String userId, boolean includeArchived, String search, int limit,
            ConversationScope scope) {
        List<Conversation> conversations = participantConversations(userId, includeArchived, search, limit, scope);
        Map<String, String> participantByConversation = new LinkedHashMap<>();
        Map<String, MessagePersistencePort.UnreadWindow> windows = unreadWindows(userId, conversations,
                participantByConversation);
        Map<String, Long> unread = messagePersistencePort.countUnreadForConversations(windows);
        return conversations.stream()
                .map(conversation -> mapper.toResult(
                        conversation,
                        unread.getOrDefault(conversation.getConversationId(), 0L),
                        conversation.isArchivedBy(participantByConversation.get(conversation.getConversationId()))))
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResult<ConversationResult> listForAdmin(String search, int page, int size) {
        String normalizedSearch = search == null || search.isBlank() ? null : search.trim();
        int safePage = Math.max(0, page);
        int safeSize = Math.clamp(size, 1, 100);
        List<Conversation> conversations = conversationPersistencePort.findAllForAdmin(
                normalizedSearch, safePage, safeSize);
        long total = conversationPersistencePort.countAllForAdmin(normalizedSearch);
        List<ConversationResult> content = conversations.stream()
                .map(conversation -> mapper.toResult(conversation, 0L, false))
                .toList();
        return new PageResult<>(content, safePage, safeSize, total);
    }

    @Transactional(readOnly = true)
    public Map<String, Long> getUnreadCounts(String userId, ConversationScope scope) {
        List<Conversation> conversations = participantConversations(userId, false, null,
                conversationPolicy.unreadScanLimit(), scope);
        Map<String, String> participantByConversation = new LinkedHashMap<>();
        Map<String, MessagePersistencePort.UnreadWindow> windows = unreadWindows(userId, conversations,
                participantByConversation);
        Map<String, Long> counts = messagePersistencePort.countUnreadForConversations(windows);
        Map<String, Long> result = new LinkedHashMap<>();
        for (Conversation conversation : conversations) {
            String id = conversation.getConversationId();
            result.put(id, counts.getOrDefault(id, 0L));
        }
        return result;
    }

    private Map<String, MessagePersistencePort.UnreadWindow> unreadWindows(String userId,
            List<Conversation> conversations, Map<String, String> participantByConversation) {
        Map<String, MessagePersistencePort.UnreadWindow> windows = new LinkedHashMap<>();
        for (Conversation conversation : conversations) {
            String participantId = participantResolver.resolve(userId, conversation);
            participantByConversation.put(conversation.getConversationId(), participantId);
            Instant lastRead = conversation.participantLastReadMap().get(participantId);
            Instant since = lastRead == null ? conversation.getCreatedAt() : lastRead;
            windows.put(conversation.getConversationId(),
                    new MessagePersistencePort.UnreadWindow(participantId, since));
        }
        return windows;
    }

    private List<Conversation> participantConversations(String userId, boolean includeArchived, String search,
            int limit, ConversationScope scope) {
        String normalizedSearch = search == null || search.isBlank() ? null : search.trim();
        if (scope == ConversationScope.BUYER) {
            return conversationPersistencePort.findByBuyer(userId, includeArchived, normalizedSearch, limit);
        }
        if (scope == ConversationScope.MERCHANT) {
            String merchantId = participantResolver.merchantIdOrNull(userId);
            if (merchantId == null) {
                return List.of();
            }
            return conversationPersistencePort.findByMerchant(
                    merchantId, userId, includeArchived, normalizedSearch, limit);
        }
        String merchantId = participantResolver.merchantIdOrNull(userId);
        return conversationPersistencePort.findByParticipant(userId, merchantId, includeArchived,
                normalizedSearch, limit);
    }

    private Conversation required(String conversationId) {
        return conversationPersistencePort.findById(conversationId)
                .orElseThrow(() -> new ChatException(ChatErrorCode.CONVERSATION_NOT_FOUND));
    }

    private ConversationResult toResult(Conversation conversation, String forUserId) {
        return mapper.toResult(conversation, unreadFor(conversation, forUserId),
                conversation.isArchivedBy(forUserId));
    }

    private long unreadFor(Conversation conversation, String participantId) {
        Instant lastRead = conversation.participantLastReadMap().get(participantId);
        Instant since = lastRead == null ? conversation.getCreatedAt() : lastRead;
        return messagePersistencePort.countUnread(conversation.getConversationId(), participantId, since);
    }
}
