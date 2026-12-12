package com.aionn.notification.application.service;

import com.aionn.notification.application.dto.notification.command.NotificationCommands;
import com.aionn.notification.application.policy.NotificationChannelPolicy;
import com.aionn.notification.application.policy.NotificationDefaultsPolicy;
import com.aionn.notification.application.port.out.NotificationPersistencePort;
import com.aionn.notification.application.port.out.NotificationRealtimePort;
import com.aionn.notification.application.port.out.NotificationSubscriptionPersistencePort;
import com.aionn.notification.application.port.out.NotificationTemplatePersistencePort;
import com.aionn.notification.domain.exception.NotificationException;
import com.aionn.notification.domain.model.Notification;
import com.aionn.notification.domain.model.NotificationSubscription;
import com.aionn.notification.domain.model.NotificationTemplate;
import com.aionn.notification.domain.valueobject.NotificationCategory;
import com.aionn.notification.domain.valueobject.NotificationChannel;
import com.aionn.notification.domain.valueobject.NotificationStatus;
import com.aionn.sharedkernel.application.port.EventPublisher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.i18n.LocaleContextHolder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NotificationDispatchServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-01T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String EVENT = "identity.password-changed";
    private static final NotificationChannelPolicy ALL_CHANNELS = channel -> true;

    @Mock
    private NotificationPersistencePort notificationPersistencePort;
    @Mock
    private NotificationTemplatePersistencePort notificationTemplatePersistencePort;
    @Mock
    private NotificationSubscriptionPersistencePort notificationSubscriptionPersistencePort;
    @Mock
    private NotificationRealtimePort realtimePort;
    @Mock
    private EventPublisher eventPublisher;
    @Mock
    private NotificationDefaultsPolicy defaultsPolicy;
    @Mock
    private com.aionn.contracts.port.notification.NotificationPreferenceQueryPort notificationPreferenceQueryPort;

    private NotificationDispatchService service() {
        return service(ALL_CHANNELS);
    }

    private NotificationDispatchService service(NotificationChannelPolicy channelPolicy) {
        when(defaultsPolicy.defaultLocale()).thenReturn("vi-VN");
        when(defaultsPolicy.englishLocale()).thenReturn("en-US");
        when(notificationPreferenceQueryPort.find(anyString()))
                .thenReturn(com.aionn.contracts.port.notification.NotificationPreferenceQueryPort
                        .NotificationPreferenceSnapshot.defaults());
        return new NotificationDispatchService(notificationPersistencePort, notificationTemplatePersistencePort,
                notificationSubscriptionPersistencePort, realtimePort, eventPublisher, defaultsPolicy,
                notificationPreferenceQueryPort, CLOCK, channelPolicy);
    }

    private static NotificationTemplate template(NotificationChannel channel) {
        return NotificationTemplate.create("tpl-" + channel, EVENT, channel,
                NotificationCategory.SECURITY, "vi-VN", "Subject", "Hello {{name}}", CLOCK);
    }

    private static Notification pending(String notiId) {
        return Notification.create(notiId, "user-1", "tpl-1", NotificationChannel.EMAIL,
                NotificationCategory.SECURITY, "Subject", "Hello", null, CLOCK);
    }

    private void echoSave() {
        when(notificationPersistencePort.save(any(Notification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private NotificationCommands.SendByEvent byEvent(List<NotificationChannel> channels) {
        return new NotificationCommands.SendByEvent("user-1", EVENT,
                NotificationCategory.SECURITY, channels, "vi-VN", "camp-1",
                Map.of("name", "Tran"));
    }

    @Test
    void prepareByEventCreatesOnePendingNotificationPerEnabledChannel() {
        when(notificationSubscriptionPersistencePort.findByUserId("user-1"))
                .thenReturn(Optional.of(NotificationSubscription.createDefault("user-1", CLOCK)));
        when(notificationTemplatePersistencePort.findByEventChannelLocale(eq(EVENT), any(), anyString()))
                .thenAnswer(invocation -> Optional.of(template(invocation.getArgument(1))));
        echoSave();

        List<Notification> prepared = service()
                .prepareByEvent(byEvent(List.of(NotificationChannel.EMAIL, NotificationChannel.SMS)));

        assertThat(prepared).hasSize(2);
        assertThat(prepared).allMatch(n -> n.getStatus() == NotificationStatus.PENDING);
        assertThat(prepared.get(0).getContent()).isEqualTo("Hello Tran");
        assertThat(prepared.get(0).getCampaignId()).isEqualTo("camp-1");
    }

    @Test
    void publishesOnlyInAppNotificationsToRealtime() {
        when(notificationSubscriptionPersistencePort.findByUserId("user-1"))
                .thenReturn(Optional.of(NotificationSubscription.createDefault("user-1", CLOCK)));
        when(notificationTemplatePersistencePort.findByEventChannelLocale(eq(EVENT), any(), anyString()))
                .thenAnswer(invocation -> Optional.of(template(invocation.getArgument(1))));
        echoSave();

        Notification created = service().prepareByEvent(byEvent(List.of(NotificationChannel.IN_APP))).get(0);

        verify(realtimePort).publishCreated("user-1", created.getNotiId(), NOW);
    }

    @Test
    void prepareByEventCreatesDefaultSubscriptionWhenMissing() {
        when(notificationSubscriptionPersistencePort.findByUserId("user-1")).thenReturn(Optional.empty());
        when(notificationSubscriptionPersistencePort.save(any(NotificationSubscription.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(notificationTemplatePersistencePort.findByEventChannelLocale(eq(EVENT), any(), anyString()))
                .thenAnswer(invocation -> Optional.of(template(invocation.getArgument(1))));
        echoSave();

        assertThat(service().prepareByEvent(byEvent(List.of(NotificationChannel.EMAIL)))).hasSize(1);
        verify(notificationSubscriptionPersistencePort).save(any(NotificationSubscription.class));
    }

    @Test
    void prepareByEventFansOutToEveryChannelWhenNoneRequested() {
        when(notificationSubscriptionPersistencePort.findByUserId("user-1"))
                .thenReturn(Optional.of(NotificationSubscription.createDefault("user-1", CLOCK)));
        when(notificationTemplatePersistencePort.findByEventChannelLocale(eq(EVENT), any(), anyString()))
                .thenAnswer(invocation -> Optional.of(template(invocation.getArgument(1))));
        echoSave();

        assertThat(service().prepareByEvent(byEvent(null)))
                .hasSize(NotificationChannel.values().length);
    }

    @Test
    void prepareByEventSkipsChannelsWithoutTemplate() {
        when(notificationSubscriptionPersistencePort.findByUserId("user-1"))
                .thenReturn(Optional.of(NotificationSubscription.createDefault("user-1", CLOCK)));
        when(notificationTemplatePersistencePort.findByEventChannelLocale(eq(EVENT), any(), anyString()))
                .thenReturn(Optional.empty());

        assertThat(service().prepareByEvent(byEvent(List.of(NotificationChannel.EMAIL)))).isEmpty();
        verify(notificationPersistencePort, never()).save(any());
    }

    @Test
    void prepareByEventSkipsChannelsDisabledBySubscription() {
        NotificationSubscription subscription = NotificationSubscription.createDefault("user-1", CLOCK);
        subscription.update(NotificationCategory.PROMOTION, NotificationChannel.EMAIL, false, CLOCK);
        when(notificationSubscriptionPersistencePort.findByUserId("user-1")).thenReturn(Optional.of(subscription));

        List<Notification> prepared = service().prepareByEvent(new NotificationCommands.SendByEvent(
                "user-1", EVENT, NotificationCategory.PROMOTION,
                List.of(NotificationChannel.EMAIL), "vi-VN", null, Map.of("name", "Tran")));

        assertThat(prepared).isEmpty();
    }

    @Test
    void prepareByEventFallsBackToDefaultLocale() {
        when(notificationSubscriptionPersistencePort.findByUserId("user-1"))
                .thenReturn(Optional.of(NotificationSubscription.createDefault("user-1", CLOCK)));
        when(notificationTemplatePersistencePort.findByEventChannelLocale(EVENT, NotificationChannel.EMAIL, "fr-FR"))
                .thenReturn(Optional.empty());
        when(notificationTemplatePersistencePort.findByEventChannelLocale(EVENT, NotificationChannel.EMAIL, "vi-VN"))
                .thenReturn(Optional.of(template(NotificationChannel.EMAIL)));
        echoSave();

        List<Notification> prepared = service().prepareByEvent(new NotificationCommands.SendByEvent(
                "user-1", EVENT, NotificationCategory.SECURITY,
                List.of(NotificationChannel.EMAIL), "fr-FR", null, Map.of("name", "Tran")));

        assertThat(prepared).hasSize(1);
    }

    @Test
    void resolvesTheEnglishLocaleFromTheRequestContextWhenNoneIsRequested() {
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        try {
            when(notificationSubscriptionPersistencePort.findByUserId("user-1"))
                    .thenReturn(Optional.of(NotificationSubscription.createDefault("user-1", CLOCK)));
            when(notificationTemplatePersistencePort.findByEventChannelLocale(EVENT, NotificationChannel.EMAIL, "en-US"))
                    .thenReturn(Optional.of(template(NotificationChannel.EMAIL)));
            echoSave();

            List<Notification> prepared = service().prepareByEvent(new NotificationCommands.SendByEvent(
                    "user-1", EVENT, NotificationCategory.SECURITY,
                    List.of(NotificationChannel.EMAIL), null, null, Map.of("name", "Tran")));

            assertThat(prepared).hasSize(1);
            verify(notificationTemplatePersistencePort).findByEventChannelLocale(EVENT, NotificationChannel.EMAIL, "en-US");
        } finally {
            LocaleContextHolder.resetLocaleContext();
        }
    }

    @Test
    void fallsBackToTheDefaultLocaleForANonEnglishRequestContext() {
        LocaleContextHolder.setLocale(Locale.forLanguageTag("vi"));
        try {
            when(notificationSubscriptionPersistencePort.findByUserId("user-1"))
                    .thenReturn(Optional.of(NotificationSubscription.createDefault("user-1", CLOCK)));
            when(notificationTemplatePersistencePort.findByEventChannelLocale(EVENT, NotificationChannel.EMAIL, "vi-VN"))
                    .thenReturn(Optional.of(template(NotificationChannel.EMAIL)));
            echoSave();

            List<Notification> prepared = service().prepareByEvent(new NotificationCommands.SendByEvent(
                    "user-1", EVENT, NotificationCategory.SECURITY,
                    List.of(NotificationChannel.EMAIL), null, null, Map.of("name", "Tran")));

            assertThat(prepared).hasSize(1);
            verify(notificationTemplatePersistencePort).findByEventChannelLocale(EVENT, NotificationChannel.EMAIL, "vi-VN");
        } finally {
            LocaleContextHolder.resetLocaleContext();
        }
    }

    @Test
    void usesVietnameseDefaultWhenThereIsNoRequestContext() {
        LocaleContextHolder.resetLocaleContext();
        when(notificationSubscriptionPersistencePort.findByUserId("user-1"))
                .thenReturn(Optional.of(NotificationSubscription.createDefault("user-1", CLOCK)));
        when(notificationTemplatePersistencePort.findByEventChannelLocale(EVENT, NotificationChannel.EMAIL, "vi-VN"))
                .thenReturn(Optional.of(template(NotificationChannel.EMAIL)));
        echoSave();

        List<Notification> prepared = service().prepareByEvent(new NotificationCommands.SendByEvent(
                "user-1", EVENT, NotificationCategory.SECURITY,
                List.of(NotificationChannel.EMAIL), null, null, Map.of("name", "Tran")));

        assertThat(prepared).hasSize(1);
        verify(notificationTemplatePersistencePort).findByEventChannelLocale(EVENT, NotificationChannel.EMAIL, "vi-VN");
    }

    @Test
    void prepareByEventSkipsCategoryDisabledInAccountSettings() {
        when(notificationSubscriptionPersistencePort.findByUserId("user-1"))
                .thenReturn(Optional.of(NotificationSubscription.createDefault("user-1", CLOCK)));
        NotificationDispatchService svc = service();
        when(notificationPreferenceQueryPort.find("user-1"))
                .thenReturn(new com.aionn.contracts.port.notification.NotificationPreferenceQueryPort
                        .NotificationPreferenceSnapshot(true, false, true, true));

        List<Notification> prepared = svc.prepareByEvent(new NotificationCommands.SendByEvent(
                "user-1", EVENT, NotificationCategory.PROMOTION,
                List.of(NotificationChannel.IN_APP), "vi-VN", null, Map.of("name", "Tran")));

        assertThat(prepared).isEmpty();
        verify(notificationPersistencePort, never()).save(any());
    }

    @Test
    void prepareByEventSkipsChannelsDisabledGlobally() {
        when(notificationSubscriptionPersistencePort.findByUserId("user-1"))
                .thenReturn(Optional.of(NotificationSubscription.createDefault("user-1", CLOCK)));
        when(notificationTemplatePersistencePort.findByEventChannelLocale(eq(EVENT), any(), anyString()))
                .thenAnswer(invocation -> Optional.of(template(invocation.getArgument(1))));
        echoSave();

        NotificationChannelPolicy emailOnly = channel -> channel == NotificationChannel.EMAIL;
        List<Notification> prepared = service(emailOnly).prepareByEvent(
                byEvent(List.of(NotificationChannel.EMAIL, NotificationChannel.SMS)));

        assertThat(prepared).hasSize(1);
        assertThat(prepared.get(0).getChannel()).isEqualTo(NotificationChannel.EMAIL);
    }

    @Test
    void prepareDirectRejectsGloballyDisabledChannel() {
        NotificationChannelPolicy emailOnly = channel -> channel == NotificationChannel.EMAIL;
        NotificationCommands.SendDirectByEvent command = new NotificationCommands.SendDirectByEvent(
                "user-1", EVENT, NotificationCategory.SECURITY, NotificationChannel.SMS,
                "0912345678", "vi-VN", null, Map.of());

        assertThatThrownBy(() -> service(emailOnly).prepareDirect(command))
                .isInstanceOf(NotificationException.class)
                .hasMessageContaining("SMS");
    }

    @Test
    void prepareDirectUsesExplicitChannel() {
        when(notificationTemplatePersistencePort.findByEventChannelLocale(EVENT, NotificationChannel.SMS, "vi-VN"))
                .thenReturn(Optional.of(template(NotificationChannel.SMS)));
        echoSave();

        Notification prepared = service().prepareDirect(new NotificationCommands.SendDirectByEvent(
                "user-1", EVENT, NotificationCategory.SECURITY, NotificationChannel.SMS,
                "0912345678", "vi-VN", null, Map.of("name", "Tran")));

        assertThat(prepared.getChannel()).isEqualTo(NotificationChannel.SMS);
        assertThat(prepared.getStatus()).isEqualTo(NotificationStatus.PENDING);
    }

    @Test
    void prepareDirectThrowsWhenTemplateMissing() {
        when(notificationTemplatePersistencePort.findByEventChannelLocale(anyString(), any(), anyString()))
                .thenReturn(Optional.empty());

        NotificationDispatchService service = service();
        NotificationCommands.SendDirectByEvent command = new NotificationCommands.SendDirectByEvent(
                "user-1", EVENT, NotificationCategory.SECURITY, NotificationChannel.SMS,
                "0912345678", "vi-VN", null, Map.of());

        assertThatThrownBy(() -> service.prepareDirect(command))
                .isInstanceOf(NotificationException.class);
    }

    @Test
    void recordSentMovesNotificationToSent() {
        when(notificationPersistencePort.findById("noti-1")).thenReturn(Optional.of(pending("noti-1")));
        echoSave();

        Notification saved = service().recordSent(new NotificationCommands.RecordSent("noti-1"));

        assertThat(saved.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(saved.getSentAt()).isEqualTo(NOW);
        verify(eventPublisher).publish(anyCollection());
    }

    @Test
    void recordFailedIncrementsRetryCount() {
        when(notificationPersistencePort.findById("noti-1")).thenReturn(Optional.of(pending("noti-1")));
        echoSave();

        Notification saved = service().recordFailed(
                new NotificationCommands.RecordFailed("noti-1", "SMTP_DOWN:timeout"));

        assertThat(saved.getRetryCount()).isEqualTo(1);
        assertThat(saved.getLastFailureReason()).isEqualTo("SMTP_DOWN:timeout");
        assertThat(saved.getStatus()).isEqualTo(NotificationStatus.PENDING);
    }

    @Test
    void recordFailedMarksFailedAfterMaxRetries() {
        Notification notification = pending("noti-1");
        when(notificationPersistencePort.findById("noti-1")).thenReturn(Optional.of(notification));
        echoSave();

        NotificationDispatchService service = service();
        for (int attempt = 0; attempt < 3; attempt++) {
            service.recordFailed(new NotificationCommands.RecordFailed("noti-1", "boom"));
        }

        assertThat(notification.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(notification.canRetry()).isFalse();
    }

    @Test
    void recordDeliveryUnknownFailsTheNotificationWithoutRepublishing() {
        when(notificationPersistencePort.findById("noti-1")).thenReturn(Optional.of(pending("noti-1")));
        echoSave();

        Notification saved = service().recordDeliveryUnknown("noti-1", "gateway timeout");

        assertThat(saved.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(saved.getRetryCount()).isEqualTo(1);
        assertThat(saved.getLastFailureReason()).isEqualTo("DELIVERY_OUTCOME_UNKNOWN:gateway timeout");
        // An ambiguous provider outcome must not fan out a failure event that could
        // trigger another delivery attempt for a message that may already have been sent.
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void recordDeliveryUnknownThrowsWhenNotificationMissing() {
        when(notificationPersistencePort.findById("nope")).thenReturn(Optional.empty());

        NotificationDispatchService service = service();

        assertThatThrownBy(() -> service.recordDeliveryUnknown("nope", "gateway timeout"))
                .isInstanceOf(NotificationException.class);
    }

    @Test
    void recordSentThrowsWhenNotificationMissing() {
        when(notificationPersistencePort.findById("nope")).thenReturn(Optional.empty());

        NotificationDispatchService service = service();
        NotificationCommands.RecordSent command = new NotificationCommands.RecordSent("nope");

        assertThatThrownBy(() -> service.recordSent(command))
                .isInstanceOf(NotificationException.class);
    }

    @Test
    void markReadRequiresOwnership() {
        when(notificationPersistencePort.findById("noti-1")).thenReturn(Optional.of(pending("noti-1")));

        NotificationDispatchService service = service();
        NotificationCommands.MarkRead command = new NotificationCommands.MarkRead("intruder", "noti-1");

        assertThatThrownBy(() -> service.markRead(command))
                .isInstanceOf(NotificationException.class);
    }

    @Test
    void markReadMovesNotificationToRead() {
        Notification notification = pending("noti-1");
        notification.markSent(CLOCK);
        when(notificationPersistencePort.findById("noti-1")).thenReturn(Optional.of(notification));
        echoSave();

        Notification saved = service().markRead(new NotificationCommands.MarkRead("user-1", "noti-1"));

        assertThat(saved.getStatus()).isEqualTo(NotificationStatus.READ);
        assertThat(saved.getReadAt()).isEqualTo(NOW);
    }

    @Test
    void deleteSoftDeletesNotification() {
        Notification notification = pending("noti-1");
        notification.markSent(CLOCK);
        when(notificationPersistencePort.findById("noti-1")).thenReturn(Optional.of(notification));
        echoSave();

        Notification saved = service().delete(new NotificationCommands.MarkDeleted("user-1", "noti-1"));

        assertThat(saved.getStatus()).isEqualTo(NotificationStatus.DELETED);
        assertThat(saved.getDeletedAt()).isEqualTo(NOW);
    }

    @Test
    void getReturnsOwnedNotification() {
        when(notificationPersistencePort.findById("noti-1")).thenReturn(Optional.of(pending("noti-1")));

        assertThat(service().get("user-1", "noti-1").getNotiId()).isEqualTo("noti-1");
    }

    @Test
    void listMineDelegatesToRepository() {
        when(notificationPersistencePort.findByUser("user-1", 20))
                .thenReturn(List.of(pending("noti-1"), pending("noti-2")));

        assertThat(service().listMine("user-1", 20)).hasSize(2);
    }

    @Test
    void findRetryableDelegatesToRepository() {
        List<NotificationChannel> channels = List.of(NotificationChannel.EMAIL);
        when(notificationPersistencePort.findRetryable(50, channels)).thenReturn(List.of(pending("noti-1")));

        assertThat(service().findRetryable(50, channels)).hasSize(1);
    }

    @Test
    void prepareByEventRendersShippingNotificationsWithANullContext() {
        when(notificationSubscriptionPersistencePort.findByUserId("user-1"))
                .thenReturn(Optional.of(NotificationSubscription.createDefault("user-1", CLOCK)));
        when(notificationTemplatePersistencePort.findByEventChannelLocale(eq(EVENT), eq(NotificationChannel.EMAIL), anyString()))
                .thenReturn(Optional.of(NotificationTemplate.create("tpl-email", EVENT,
                        NotificationChannel.EMAIL, NotificationCategory.SHIPPING, "vi-VN",
                        "Subject", "Hello", CLOCK)));
        echoSave();

        List<Notification> prepared = service().prepareByEvent(new NotificationCommands.SendByEvent(
                "user-1", EVENT, NotificationCategory.SHIPPING,
                List.of(NotificationChannel.EMAIL), "vi-VN", null, null));

        assertThat(prepared).hasSize(1);
        assertThat(prepared.get(0).getContent()).isEqualTo("Hello");
    }

    @Test
    void prepareByEventHandlesChatAndSystemCategories() {
        when(notificationSubscriptionPersistencePort.findByUserId("user-1"))
                .thenReturn(Optional.of(NotificationSubscription.createDefault("user-1", CLOCK)));
        when(notificationTemplatePersistencePort.findByEventChannelLocale(eq(EVENT), eq(NotificationChannel.IN_APP), anyString()))
                .thenReturn(Optional.of(template(NotificationChannel.IN_APP)));
        echoSave();

        List<Notification> chat = service().prepareByEvent(new NotificationCommands.SendByEvent(
                "user-1", EVENT, NotificationCategory.CHAT, List.of(NotificationChannel.IN_APP),
                "vi-VN", null, Map.of("name", "Tran")));
        List<Notification> system = service().prepareByEvent(new NotificationCommands.SendByEvent(
                "user-1", EVENT, NotificationCategory.SYSTEM, List.of(NotificationChannel.IN_APP),
                "vi-VN", null, Map.of("name", "Tran")));

        assertThat(chat).hasSize(1);
        assertThat(system).hasSize(1);
    }

    @Test
    void prepareByEventAccumulatesChatNotificationPerConversation() {
        when(notificationSubscriptionPersistencePort.findByUserId("user-1"))
                .thenReturn(Optional.of(NotificationSubscription.createDefault("user-1", CLOCK)));
        NotificationTemplate chatTemplate = NotificationTemplate.create("tpl-chat", EVENT,
                NotificationChannel.IN_APP, NotificationCategory.CHAT, "vi-VN",
                "{{name}} vừa gửi tin nhắn", "{{message}}", CLOCK);
        when(notificationTemplatePersistencePort.findByEventChannelLocale(
                eq(EVENT), eq(NotificationChannel.IN_APP), anyString()))
                .thenReturn(Optional.of(chatTemplate));
        Notification existing = Notification.create("noti-chat", "user-1", "tpl-chat",
                NotificationChannel.IN_APP, NotificationCategory.CHAT,
                "old subject", "old message", null, "chat:conv-1", CLOCK);
        existing.markSent(CLOCK);
        existing.markRead(CLOCK);
        when(notificationPersistencePort.findReusableChat("user-1", "chat:conv-1"))
                .thenReturn(Optional.of(existing));
        echoSave();

        List<Notification> prepared = service().prepareByEvent(new NotificationCommands.SendByEvent(
                "user-1", EVENT, NotificationCategory.CHAT, List.of(NotificationChannel.IN_APP),
                "vi-VN", null, Map.of(
                        "name", "Buyer 001",
                        "message", "hello again",
                        "conversationId", "conv-1")));

        assertThat(prepared).isEmpty();
        assertThat(existing.getContent()).isEqualTo("hello again");
        assertThat(existing.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(existing.getReadAt()).isNull();
        verify(notificationPersistencePort).save(existing);
        verify(realtimePort).publishCreated("user-1", "noti-chat", existing.getCreatedAt());
    }

    @Test
    void prepareByEventStoresConversationDedupeKeyForNewChatNotification() {
        when(notificationSubscriptionPersistencePort.findByUserId("user-1"))
                .thenReturn(Optional.of(NotificationSubscription.createDefault("user-1", CLOCK)));
        NotificationTemplate chatTemplate = NotificationTemplate.create("tpl-chat", EVENT,
                NotificationChannel.IN_APP, NotificationCategory.CHAT, "vi-VN",
                "{{name}} vừa gửi tin nhắn", "{{message}}", CLOCK);
        when(notificationTemplatePersistencePort.findByEventChannelLocale(
                eq(EVENT), eq(NotificationChannel.IN_APP), anyString()))
                .thenReturn(Optional.of(chatTemplate));
        when(notificationPersistencePort.findReusableChat("user-1", "chat:conv-1"))
                .thenReturn(Optional.empty());
        echoSave();

        List<Notification> prepared = service().prepareByEvent(new NotificationCommands.SendByEvent(
                "user-1", EVENT, NotificationCategory.CHAT, List.of(NotificationChannel.IN_APP),
                "vi-VN", null, Map.of(
                        "name", "Buyer 001",
                        "message", "hello",
                        "conversationId", "conv-1")));

        assertThat(prepared).hasSize(1);
        assertThat(prepared.get(0).getDedupeKey()).isEqualTo("chat:conv-1");
        assertThat(prepared.get(0).getContent()).isEqualTo("hello");
    }

    @Test
    void pageMineReturnsPagedNotificationsAndUnreadCount() {
        NotificationDispatchService dispatch = service();
        when(notificationPersistencePort.findByUser("user-1", 0, 10))
                .thenReturn(List.of());
        when(notificationPersistencePort.countByUser("user-1")).thenReturn(0L);
        when(notificationPersistencePort.countUnreadByUser("user-1")).thenReturn(4L);

        var page = dispatch.pageMine("user-1", 0, 10);

        assertEquals(0L, page.totalElements());
        assertEquals(List.of(), page.content());
        assertEquals(4L, dispatch.unreadCount("user-1"));
    }
}
