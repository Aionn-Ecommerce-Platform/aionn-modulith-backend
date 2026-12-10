package com.aionn.chat.infrastructure.listener;

import com.aionn.sharedkernel.util.IdGenerator;

import com.aionn.chat.application.port.out.ConversationPersistencePort;
import com.aionn.chat.application.port.out.PresenceTracker;
import com.aionn.chat.application.port.out.observability.ChatMetricsPort;
import com.aionn.chat.domain.event.ChatEvents;
import com.aionn.chat.domain.model.Conversation;
import com.aionn.chat.domain.valueobject.Participant;
import com.aionn.chat.domain.valueobject.ParticipantRole;
import com.aionn.contracts.event.chat.MessageSentIntegrationEvent;
import com.aionn.contracts.port.catalog.MerchantQueryPort;
import com.aionn.contracts.port.identity.UserProfileLookupPort;
import com.aionn.contracts.port.identity.UserProfileLookupPort.UserProfile;
import com.aionn.contracts.publisher.IntegrationEventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.HashSet;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class MessageSentListener {

    private final ConversationPersistencePort conversationPersistencePort;
    private final PresenceTracker presenceTracker;
    private final IntegrationEventPublisher integrationEventPublisher;
    private final MerchantQueryPort merchantQueryPort;
    private final UserProfileLookupPort userProfileLookupPort;
    private final ChatMetricsPort chatMetrics;
    private final Clock clock;

    @EventListener
    // Publishing notifications appends to the transactional outbox, so this is a write transaction.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onMessageSent(ChatEvents.MessageSent event) {
        if (event.recipientIds() == null || event.recipientIds().isEmpty()) {
            return;
        }

        Conversation conversation = conversationPersistencePort.findById(event.conversationId()).orElse(null);
        if (conversation == null) {
            return;
        }

        Participant sender = conversation.getParticipants().stream()
                .filter(p -> p.userId().equals(event.senderId()))
                .findFirst()
                .orElse(null);
        String senderDisplayName = resolveSenderDisplayName(sender, conversation, event);
        String preview = event.payload() == null || event.payload().body() == null
                ? ""
                : event.payload().body();
        if (preview.length() > 200) {
            preview = preview.substring(0, 200);
        }

        Set<String> recipientUserIds = new HashSet<>();
        for (String recipientId : event.recipientIds()) {
            recipientUserIds.add(merchantQueryPort.findOwnerIdByMerchantId(recipientId)
                    .orElse(recipientId));
        }
        Set<String> onlineRecipients = presenceTracker.filterOnline(recipientUserIds);
        for (String recipientId : recipientUserIds) {
            if (onlineRecipients.contains(recipientId)) {
                log.debug("Skipping push notification for online recipient {}", recipientId);
                continue;
            }

            MessageSentIntegrationEvent integrationEvent = new MessageSentIntegrationEvent(
                    IdGenerator.ulid(),
                    event.conversationId(),
                    event.messageId(),
                    event.senderId(),
                    recipientId,
                    senderDisplayName,
                    preview,
                    clock.instant());

            integrationEventPublisher.publish(integrationEvent);
            chatMetrics.pushNotificationDispatched("queued");
            log.debug("Published MessageSentIntegrationEvent for offline recipient {}", recipientId);
        }
    }

    private String resolveSenderDisplayName(Participant sender, Conversation conversation,
            ChatEvents.MessageSent event) {
        // Support replies are branded as "Aionn Support" everywhere (chat list, notifications)
        // instead of exposing the individual agent's name.
        if (conversation != null
                && Conversation.SUPPORT_PEER_ID.equals(conversation.getMerchantId())
                && isSupportSender(sender, event)) {
            return "Aionn Support";
        }
        if (sender != null && hasText(sender.displayName())) {
            return sender.displayName().trim();
        }
        if (hasText(event.senderId())) {
            UserProfile profile = userProfileLookupPort
                    .findProfiles(Set.of(event.senderId()))
                    .get(event.senderId());
            if (profile != null) {
                if (hasText(profile.displayName())) {
                    return profile.displayName().trim();
                }
                if (hasText(profile.username())) {
                    return profile.username().trim();
                }
            }
        }
        return event.senderRole() == ParticipantRole.MERCHANT ? "Cửa hàng" : "Người dùng";
    }

    private static boolean isSupportSender(Participant sender, ChatEvents.MessageSent event) {
        if (sender != null) {
            return sender.role() == ParticipantRole.SUPPORT;
        }
        return event.senderRole() == ParticipantRole.SUPPORT;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
