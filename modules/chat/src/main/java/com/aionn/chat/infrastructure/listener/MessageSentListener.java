package com.aionn.chat.infrastructure.listener;

import com.aionn.sharedkernel.util.IdGenerator;

import com.aionn.chat.application.port.out.ConversationPersistencePort;
import com.aionn.chat.application.port.out.PresenceTracker;
import com.aionn.chat.application.port.out.observability.ChatMetricsPort;
import com.aionn.chat.domain.event.ChatEvents;
import com.aionn.chat.domain.model.Conversation;
import com.aionn.chat.domain.valueobject.Participant;
import com.aionn.contracts.event.chat.MessageSentIntegrationEvent;
import com.aionn.contracts.port.catalog.MerchantQueryPort;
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
        String senderDisplayName = sender == null || sender.displayName() == null
                ? event.senderId()
                : sender.displayName();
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
}
