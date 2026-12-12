package com.aionn.notification.application.service;

import com.aionn.notification.domain.valueobject.NotificationCategory;
import java.util.Optional;

import com.aionn.notification.application.dto.notification.command.NotificationCommands;
import com.aionn.notification.application.policy.NotificationChannelPolicy;
import com.aionn.notification.application.policy.NotificationDefaultsPolicy;
import com.aionn.notification.application.port.out.NotificationPersistencePort;
import com.aionn.notification.application.port.out.NotificationRealtimePort;
import com.aionn.notification.application.port.out.NotificationSubscriptionPersistencePort;
import com.aionn.notification.application.port.out.NotificationTemplatePersistencePort;
import com.aionn.contracts.port.notification.NotificationPreferenceQueryPort;
import com.aionn.contracts.port.notification.NotificationPreferenceQueryPort.NotificationPreferenceSnapshot;
import com.aionn.notification.domain.exception.NotificationErrorCode;
import com.aionn.notification.domain.exception.NotificationException;
import com.aionn.notification.domain.model.Notification;
import com.aionn.notification.domain.model.NotificationSubscription;
import com.aionn.notification.domain.model.NotificationTemplate;
import com.aionn.notification.domain.valueobject.NotificationChannel;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.sharedkernel.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class NotificationDispatchService {

    private static final String ENGLISH_LANGUAGE = "en";

    private final NotificationPersistencePort notificationPersistencePort;
    private final NotificationTemplatePersistencePort notificationTemplatePersistencePort;
    private final NotificationSubscriptionPersistencePort notificationSubscriptionPersistencePort;
    private final NotificationRealtimePort realtimePort;
    private final EventPublisher eventPublisher;
    private final NotificationDefaultsPolicy defaultsPolicy;
    private final NotificationPreferenceQueryPort notificationPreferenceQueryPort;
    private final Clock clock;
    private final NotificationChannelPolicy channelPolicy;

    public List<Notification> prepareByEvent(NotificationCommands.SendByEvent command) {
        NotificationSubscription subscription = notificationSubscriptionPersistencePort.findByUserId(command.userId())
                .orElseGet(() -> notificationSubscriptionPersistencePort.save(
                        NotificationSubscription.createDefault(command.userId(), clock)));

        List<NotificationChannel> requested = command.channels() == null || command.channels().isEmpty()
                ? Arrays.asList(NotificationChannel.values())
                : command.channels();

        String locale = resolveLocale(command.locale());
        NotificationPreferenceSnapshot preferences = notificationPreferenceQueryPort.find(command.userId());
        List<Notification> prepared = new ArrayList<>();
        for (NotificationChannel channel : requested) {
            if (!channelPolicy.isEnabled(channel)) {
                log.debug("Skipping {} for user {} - channel disabled", channel, command.userId());
                continue;
            }
            if (!subscription.isEnabled(command.category(), channel)) {
                log.debug("Skipping {} for user {} - subscription disabled", channel, command.userId());
                continue;
            }
            if (!isCategoryEnabled(command.category(), preferences)) {
                log.debug("Skipping {} for user {} - account setting disabled",
                        command.category(), command.userId());
                continue;
            }
            NotificationTemplate template = findTemplate(command.eventType(), channel, locale).orElse(null);
            if (template == null) {
                log.warn("No template for event={} channel={} locale={}; skipping",
                        command.eventType(), channel, locale);
                continue;
            }
            String dedupeKey = chatDedupeKey(command.category(), channel, command.context());
            if (dedupeKey != null) {
                Optional<Notification> reusable = notificationPersistencePort
                        .findReusableChat(command.userId(), dedupeKey);
                if (reusable.isPresent()) {
                    NotificationTemplate.Rendered rendered = template.render(
                            command.context() == null ? Map.of() : command.context());
                    Notification notification = reusable.get();
                    notification.refreshChat(rendered.subject(), rendered.content(), clock);
                    Notification saved = notificationPersistencePort.save(notification);
                    realtimePort.publishCreated(saved.getUserId(), saved.getNotiId(), saved.getCreatedAt());
                    continue;
                }
            }
            prepared.add(persistPending(template, command.userId(), channel,
                    command.category(), command.campaignId(), command.context(), dedupeKey));
        }
        return prepared;
    }

    public Notification prepareDirect(NotificationCommands.SendDirectByEvent command) {
        if (!channelPolicy.isEnabled(command.channel())) {
            throw new NotificationException(NotificationErrorCode.CHANNEL_DISABLED,
                    "Notification channel " + command.channel() + " is disabled");
        }
        String locale = resolveLocale(command.locale());
        NotificationTemplate template = findTemplate(command.eventType(), command.channel(), locale)
                .orElseThrow(() -> new NotificationException(
                        NotificationErrorCode.TEMPLATE_NOT_FOUND,
                        "No template for event=" + command.eventType()
                                + " channel=" + command.channel()
                                + " locale=" + locale));
        return persistPending(template, command.userId(), command.channel(),
                command.category(), command.campaignId(), command.context(), null);
    }

    /**
     * Persists an administrator-authored notification. No template is involved:
     * the subject and content are stored exactly as the admin typed them.
     */
    public List<Notification> prepareCustom(NotificationCommands.SendCustom command) {
        NotificationSubscription subscription = notificationSubscriptionPersistencePort.findByUserId(command.userId())
                .orElseGet(() -> notificationSubscriptionPersistencePort.save(
                        NotificationSubscription.createDefault(command.userId(), clock)));
        NotificationCategory category = command.category() == null
                ? NotificationCategory.SYSTEM
                : command.category();
        List<NotificationChannel> requested = command.channels() == null || command.channels().isEmpty()
                ? List.of(NotificationChannel.IN_APP)
                : command.channels();
        NotificationPreferenceSnapshot preferences = notificationPreferenceQueryPort.find(command.userId());
        List<Notification> prepared = new ArrayList<>();
        for (NotificationChannel channel : requested) {
            if (!channelPolicy.isEnabled(channel)) {
                log.debug("Skipping custom {} for user {} - channel disabled", channel, command.userId());
                continue;
            }
            if (!subscription.isEnabled(category, channel)) {
                log.debug("Skipping custom {} for user {} - subscription disabled", channel, command.userId());
                continue;
            }
            if (!isCategoryEnabled(category, preferences)) {
                log.debug("Skipping custom {} for user {} - account setting disabled", category, command.userId());
                continue;
            }
            Notification notification = Notification.create(IdGenerator.ulid(), command.userId(), null,
                    channel, category, command.subject(), command.content(), command.campaignId(), clock);
            Notification saved = notificationPersistencePort.save(notification);
            if (channel == NotificationChannel.IN_APP) {
                realtimePort.publishCreated(saved.getUserId(), saved.getNotiId(), saved.getCreatedAt());
            }
            prepared.add(saved);
        }
        return prepared;
    }

    public Notification recordSent(NotificationCommands.RecordSent command) {
        Notification notification = required(command.notiId());
        notification.markSent(clock);
        Notification saved = notificationPersistencePort.save(notification);
        eventPublisher.publish(notification.pullEvents());
        return saved;
    }

    public Notification recordFailed(NotificationCommands.RecordFailed command) {
        Notification notification = required(command.notiId());
        notification.markFailed(command.reason(), clock);
        Notification saved = notificationPersistencePort.save(notification);
        eventPublisher.publish(notification.pullEvents());
        return saved;
    }

    public Notification recordDeliveryUnknown(String notificationId, String reason) {
        Notification notification = required(notificationId);
        notification.markDeliveryUnknown(reason, clock);
        return notificationPersistencePort.save(notification);
    }

    public Notification markRead(NotificationCommands.MarkRead command) {
        Notification notification = ownedBy(command.notiId(), command.userId());
        notification.markRead(clock);
        Notification saved = notificationPersistencePort.save(notification);
        eventPublisher.publish(notification.pullEvents());
        return saved;
    }

    public Notification delete(NotificationCommands.MarkDeleted command) {
        Notification notification = ownedBy(command.notiId(), command.userId());
        notification.softDelete(clock);
        Notification saved = notificationPersistencePort.save(notification);
        eventPublisher.publish(notification.pullEvents());
        return saved;
    }

    @Transactional(readOnly = true)
    public Notification get(String userId, String notiId) {
        return ownedBy(notiId, userId);
    }

    @Transactional(readOnly = true)
    public List<Notification> listMine(String userId, int limit) {
        return notificationPersistencePort.findByUser(userId, limit);
    }

    public record NotificationPage(List<Notification> content, long totalElements) {
    }

    @Transactional(readOnly = true)
    public NotificationPage pageMine(String userId, int page, int limit) {
        return new NotificationPage(
                notificationPersistencePort.findByUser(userId, page, limit),
                notificationPersistencePort.countByUser(userId));
    }

    @Transactional(readOnly = true)
    public long unreadCount(String userId) {
        return notificationPersistencePort.countUnreadByUser(userId);
    }

    @Transactional(readOnly = true)
    public List<Notification> findRetryable(int batchSize, List<NotificationChannel> channels) {
        return notificationPersistencePort.findRetryable(batchSize, channels);
    }

    private Notification persistPending(NotificationTemplate template, String userId,
            NotificationChannel channel, NotificationCategory category,
            String campaignId, Map<String, String> context, String dedupeKey) {
        NotificationTemplate.Rendered rendered = template.render(context == null ? Map.of() : context);
        Notification notification = Notification.create(IdGenerator.ulid(), userId,
                template.getTemplateId(), channel, category,
                rendered.subject(), rendered.content(), campaignId, dedupeKey, clock);
        Notification saved = notificationPersistencePort.save(notification);
        if (channel == NotificationChannel.IN_APP) {
            realtimePort.publishCreated(saved.getUserId(), saved.getNotiId(), saved.getCreatedAt());
        }
        return saved;
    }

    private static String chatDedupeKey(NotificationCategory category,
            NotificationChannel channel, Map<String, String> context) {
        if (category != NotificationCategory.CHAT
                || channel != NotificationChannel.IN_APP
                || context == null) {
            return null;
        }
        String conversationId = context.get("conversationId");
        return conversationId == null || conversationId.isBlank()
                ? null
                : "chat:" + conversationId;
    }

    private Optional<NotificationTemplate> findTemplate(String eventType,
            NotificationChannel channel, String locale) {
        return notificationTemplatePersistencePort.findByEventChannelLocale(eventType, channel, locale)
                .or(() -> notificationTemplatePersistencePort.findByEventChannelLocale(
                        eventType, channel, defaultsPolicy.defaultLocale()));
    }

    /**
     * Account settings expose four coarse toggles. Transaction and security messages are
     * contractual (receipts, password changes) and therefore stay enabled regardless.
     */
    private static boolean isCategoryEnabled(NotificationCategory category,
            NotificationPreferenceSnapshot preferences) {
        return switch (category) {
            case ORDER, SECURITY, TRANSACTION -> true;
            case SHIPPING -> preferences.orderUpdatesEnabled();
            case PROMOTION -> preferences.promotionsEnabled();
            case CHAT -> preferences.chatEnabled();
            case SYSTEM -> preferences.systemEnabled();
        };
    }

    private String resolveLocale(String requested) {
        String language = null;
        if (requested != null && !requested.isBlank()) {
            language = Locale.forLanguageTag(requested).getLanguage();
        } else if (LocaleContextHolder.getLocaleContext() != null) {
            language = LocaleContextHolder.getLocale().getLanguage();
        }
        // Async/outbox listeners have no request locale; a Vietnamese-first platform must not fall
        // back to the JVM default (often en-US) in that case.
        return ENGLISH_LANGUAGE.equalsIgnoreCase(language)
                ? defaultsPolicy.englishLocale()
                : defaultsPolicy.defaultLocale();
    }

    private Notification ownedBy(String notiId, String userId) {
        Notification notification = required(notiId);
        notification.ensureOwnedBy(userId);
        return notification;
    }

    private Notification required(String notiId) {
        return notificationPersistencePort.findById(notiId)
                .orElseThrow(() -> new NotificationException(NotificationErrorCode.NOTIFICATION_NOT_FOUND));
    }
}
