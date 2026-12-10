package com.aionn.chat.infrastructure.listener;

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
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MessageSentListenerTest {

    @Test
    void queuesOfflineNotificationInsideWritableTransaction() {
        ConversationPersistencePort conversations = mock(ConversationPersistencePort.class);
        PresenceTracker presence = mock(PresenceTracker.class);
        IntegrationEventPublisher publisher = mock(IntegrationEventPublisher.class);
        ChatMetricsPort metrics = mock(ChatMetricsPort.class);
        MerchantQueryPort merchantQueryPort = mock(MerchantQueryPort.class);
        UserProfileLookupPort userProfileLookupPort = mock(UserProfileLookupPort.class);
        Conversation conversation = mock(Conversation.class);
        when(conversations.findById("conversation")).thenReturn(Optional.of(conversation));
        when(conversation.getParticipants()).thenReturn(List.of());
        when(presence.filterOnline(Set.of("recipient"))).thenReturn(Set.of());
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isFalse();
            return null;
        }).when(publisher).publish(any());

        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        MessageSentListener target = new MessageSentListener(conversations, presence, publisher, merchantQueryPort,
                userProfileLookupPort, metrics, Clock.fixed(now, ZoneOffset.UTC));
        ProxyFactory factory = new ProxyFactory(target);
        TransactionInterceptor interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(new TestTransactionManager());
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        factory.addAdvice(interceptor);
        MessageSentListener listener = (MessageSentListener) factory.getProxy();

        listener.onMessageSent(new ChatEvents.MessageSent("conversation", "message", "sender", null,
                List.of("recipient"), null, null, now));

        verify(publisher).publish(any());
        verify(metrics).pushNotificationDispatched("queued");
    }

    @Test
    void resolvesMissingParticipantNameFromUserProfile() {
        ConversationPersistencePort conversations = mock(ConversationPersistencePort.class);
        PresenceTracker presence = mock(PresenceTracker.class);
        IntegrationEventPublisher publisher = mock(IntegrationEventPublisher.class);
        ChatMetricsPort metrics = mock(ChatMetricsPort.class);
        MerchantQueryPort merchantQueryPort = mock(MerchantQueryPort.class);
        UserProfileLookupPort userProfileLookupPort = mock(UserProfileLookupPort.class);
        Conversation conversation = mock(Conversation.class);
        when(conversations.findById("conversation")).thenReturn(Optional.of(conversation));
        when(conversation.getParticipants()).thenReturn(List.of());
        when(presence.filterOnline(Set.of("recipient"))).thenReturn(Set.of());
        when(userProfileLookupPort.findProfiles(Set.of("support-agent")))
                .thenReturn(Map.of("support-agent",
                        new UserProfile("support-agent", "cs_admin_01", "Lê Thu Hương", null)));

        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        MessageSentListener listener = new MessageSentListener(conversations, presence, publisher, merchantQueryPort,
                userProfileLookupPort, metrics, Clock.fixed(now, ZoneOffset.UTC));

        listener.onMessageSent(new ChatEvents.MessageSent("conversation", "message", "support-agent",
                ParticipantRole.SUPPORT, List.of("recipient"), null, null, now));

        ArgumentCaptor<MessageSentIntegrationEvent> event = ArgumentCaptor.forClass(MessageSentIntegrationEvent.class);
        verify(publisher).publish(event.capture());
        assertThat(event.getValue().senderDisplayName()).isEqualTo("Lê Thu Hương");
    }

    @Test
    void supportThreadUsesBrandedSupportName() {
        ConversationPersistencePort conversations = mock(ConversationPersistencePort.class);
        PresenceTracker presence = mock(PresenceTracker.class);
        IntegrationEventPublisher publisher = mock(IntegrationEventPublisher.class);
        ChatMetricsPort metrics = mock(ChatMetricsPort.class);
        MerchantQueryPort merchantQueryPort = mock(MerchantQueryPort.class);
        UserProfileLookupPort userProfileLookupPort = mock(UserProfileLookupPort.class);
        Conversation conversation = mock(Conversation.class);
        when(conversations.findById("conversation")).thenReturn(Optional.of(conversation));
        when(conversation.getMerchantId()).thenReturn(Conversation.SUPPORT_PEER_ID);
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        when(conversation.getParticipants()).thenReturn(List.of(
                new Participant("support-agent", ParticipantRole.SUPPORT, "Lê Thu Hằng", null, now, null)));
        when(presence.filterOnline(Set.of("recipient"))).thenReturn(Set.of());

        MessageSentListener listener = new MessageSentListener(conversations, presence, publisher, merchantQueryPort,
                userProfileLookupPort, metrics, Clock.fixed(now, ZoneOffset.UTC));

        listener.onMessageSent(new ChatEvents.MessageSent("conversation", "message", "support-agent",
                ParticipantRole.SUPPORT, List.of("recipient"), null, null, now));

        ArgumentCaptor<MessageSentIntegrationEvent> event = ArgumentCaptor.forClass(MessageSentIntegrationEvent.class);
        verify(publisher).publish(event.capture());
        assertThat(event.getValue().senderDisplayName()).isEqualTo("Aionn Support");
    }

    private static class TestTransactionManager extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            // No resources to open; the superclass manages the transaction state asserted by this test.
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            // No backing resource to commit; this test only checks the transaction surrounding publication.
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            // No backing resource to roll back; the superclass still clears the thread-bound transaction state.
        }
    }
}
