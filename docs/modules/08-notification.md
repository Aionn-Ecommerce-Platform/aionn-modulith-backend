# 08. Notification

**Gradle module:** `:modules:notification`

## Boundary

Notification owns templates, notification records, delivery attempts, channel
subscriptions, device tokens and delivery analytics. Other modules submit
notifications through shared events or through `IdentityNotificationPort`; they
do not call SMTP, SMS or push providers directly.

```mermaid
flowchart TB
    Clients[Admin API / module ports / integration-event listeners] --> Intake[Notification adapters and event listeners]
    Intake --> App[Notification application services]

    subgraph Storage[Module-owned storage]
        DB[(Notification PostgreSQL)]
    end

    subgraph Ports[Provider ports]
        Senders[Email / SMS / push senders]
        STOMP[STOMP realtime]
    end

    subgraph Shared[Shared contracts]
        Contracts[Notification contract and integration events<br/>delivery port, security, chat, shipping, inventory, catalog events]
    end

    App --> DB
    App --> Senders
    App --> STOMP
    App --> Contracts
```

## Delivery flow

`NotificationDispatchService` resolves the recipient/channel policy, templates
and persisted records. `NotificationDeliveryOrchestrator` routes each persisted
notification to a `ChannelSender`:

| Channel | Sender wiring |
|---|---|
| `EMAIL` | `SmtpEmailSender` when `notification.email.provider=smtp`; `LoggingEmailSender` when `logging`. Other provider values register no EMAIL sender. |
| `SMS` | `TwilioSmsSender` when `notification.sms.provider=twilio`; `LoggingSmsSender` when `logging`. Twilio requires account SID, auth token and from number. Other provider values register no SMS sender. |
| `PUSH` | `LoggingPushSender` when `notification.push.provider=logging`; device-token registration and VAPID public key endpoints exist, while push transport is logging-only. |
| `IN_APP` | `InAppSender`, persisted inbox row and STOMP realtime publish. |

A channel with no registered sender raises `PROVIDER_NOT_FOUND`. Queued delivery
catches the exception and leaves the notification `PENDING` for the retry sweep.

```mermaid
sequenceDiagram
    participant Producer as Event listener or port
    participant Dispatch as NotificationDispatchService
    participant DB as Notification database
    participant Exec as notificationTaskExecutor
    participant Sender as ChannelSender
    participant Sweep as NotificationRetryScheduler

    Producer->>Dispatch: prepareByEvent or prepareDirect
    Dispatch->>DB: persist PENDING notification rows
    Dispatch-->>Producer: queued notifications
    Producer->>Exec: deliverQueuedAsync
    Exec->>Sender: send provider message
    Sender-->>Exec: success or failure
    Exec->>DB: mark SENT, pending retry, or FAILED
    Sweep->>DB: select retryable PENDING rows
    Sweep->>Sender: retry delivery
    Sweep->>DB: update notification and attempt state
```

### Event intake and filtering

Event-path dispatch checks channel enablement, per-user subscription settings,
Identity notification preferences and a matching template for the event/channel/
locale. Missing templates are logged and skipped. Direct dispatch throws
`CHANNEL_DISABLED` or `TEMPLATE_NOT_FOUND` instead. Custom admin notifications
bypass templates and default to `IN_APP` when no channel is specified.

`prepareByEvent` handles chat in-app notifications specially: a fixed
`chat:<conversationId>` dedupe key lets an existing chat notification be
refreshed rather than creating one row per message.

Event listeners persist records and hand them to `notificationTaskExecutor`
rather than doing provider I/O on the outbox listener thread. `IN_APP` rows are
also published through `NotificationRealtimePort` for realtime delivery.

### Delivery attempts, retries and failure states

Delivery attempt claiming prevents concurrent sends while an attempt is active.
A `STARTED` attempt older than five minutes is marked stale (`STALE_ATTEMPT`)
so the retry sweep can start another attempt; a slow provider call can overlap
with its retry. A successful delivery marks the notification `SENT`; a provider
failure marks it failed and keeps it retryable while `retryCount < 3`. After the
third failure it becomes terminal `FAILED`. Disabled channels leave pending rows
untouched so enabling the channel later can resume them.

Provider failures returned as a failed `DeliveryResult` (including
`TwilioSmsSender` and `SmtpEmailSender`, which catch provider exceptions and
return `SMS_SEND_FAILED` / `MAIL_SEND_FAILED`) are recorded through
`markFailed`: the row stays `PENDING` with an incremented `retryCount` while
below 3, so the retry sweep may resend it. A runtime exception thrown directly by
`ChannelSender.send` reaches `DELIVERY_OUTCOME_UNKNOWN`, marks the row `FAILED`
immediately and keeps it out of the retry sweep because the provider outcome is
unresolved. A notification whose owner delivery is already in progress is left
untouched for the next sweep. Rate-limited notifications remain pending.

`NotificationRetryScheduler` is the durability net for rejected async tasks,
restarts, provider outages and retryable failures. It processes only
`PENDING` rows below the retry limit on enabled channels.

## API surface

| Route group | Purpose |
|---|---|
| `/api/v1/notifications` | Current user's in-app notification list, detail, unread count, mark-read and delete; admin event/custom dispatch. |
| `/api/v1/notifications/push/public-key` | Web-push VAPID public key. |
| `/api/v1/notifications/subscriptions/me` | Per-user subscription settings and device-token list/register/remove. |
| `/api/v1/notifications/analytics` | Admin delivery/campaign analytics. |

User endpoints require authentication and ownership. Admin dispatch and
analytics require `SYSTEM_ADMIN` or `CS_ADMIN`.

## Data model

`V9.0__init_notification_schema.sql` creates five tables. Only
`notification_delivery_attempts` declares a foreign key, to `notifications`.
User IDs are Identity values stored without cross-module FKs.

```mermaid
erDiagram
    notifications ||--o{ notification_delivery_attempts : attempts

    notification_templates {
        varchar template_id PK
        varchar event_type
        varchar channel
        varchar category
        varchar locale
        boolean is_active
    }
    notifications {
        varchar noti_id PK
        varchar user_id
        varchar template_id
        varchar channel
        varchar category
        varchar status
        int retry_count
        varchar dedupe_key
    }
    notification_delivery_attempts {
        varchar attempt_id PK
        varchar notification_id FK
        varchar channel
        int attempt_number
        varchar status
        varchar provider_message_id
    }
    device_tokens {
        varchar token_id PK
        varchar user_id
        varchar device_token
        boolean is_active
    }
    notification_subscriptions {
        varchar user_id PK
        jsonb settings
        bigint version
    }
```

| Table | What it stores and key relationships |
|---|---|
| `notification_templates` | Event/channel/locale template with subject, content, placeholder list, version and active flag. `template_id` is the PK; `(event_type, channel, locale)` is unique. |
| `notifications` | Persisted outbound/in-app notification: owner, optional template, channel, category, priority, rendered subject/content, campaign, status, retry count, failure reason and read/sent/deleted timestamps. `noti_id` is the PK; indexes support user/channel/status, retry and campaign queries. |
| `notification_delivery_attempts` | Per-notification provider attempt with attempt number, status, provider message ID and error. `attempt_id` is the PK; `notification_id` references `notifications`; `(notification_id, attempt_number)` is unique. |
| `device_tokens` | Registered push tokens per user, OS, active flag and timestamps. `token_id` is the PK; `(user_id, device_token)` is unique. |
| `notification_subscriptions` | Per-user channel/category settings stored as JSONB. `user_id` is the PK. |

## Ports and events

### Inbound ports and events

| Caller | Inbound port | Inbound event | Purpose |
|---|---|---|---|
| Identity | `IdentityNotificationPort` | — | Send registration/email/phone OTPs and security notifications through persisted async delivery. |
| Identity | — | `PasswordResetRequestedIntegrationEvent`, `PasswordChangedIntegrationEvent`, `EmailChangedIntegrationEvent`, `PhoneChangedIntegrationEvent` | Queue security notifications for password/email/phone events. |
| Chat | — | `MessageSentIntegrationEvent` | Create/refresh an in-app chat notification for an offline recipient. |
| Catalog | — | `MerchantFollowerNotificationIntegrationEvent` | Notify merchant followers about a new product, voucher or flash sale. |
| Catalog | — | `ProductBackInStockIntegrationEvent` | Notify a user whose stock alert is pending. |
| Inventory | — | `SafetyStockBreachedIntegrationEvent` | Notify the merchant owner about low stock. |
| Inventory | — | `StockCommittedIntegrationEvent`, `StockReservationFailedIntegrationEvent` | Log inventory events for cross-module observability; no user notification is queued. |
| Shipping | — | `ShipmentDeliveryFailedIntegrationEvent` | Notify the buyer on in-app/push channels. |
| Shipping | — | `ShipmentReturnedIntegrationEvent` | Notify the merchant owner on in-app/push channels. |

### Outbound ports and events

| Destination | Outbound port / publisher | Outbound event | Purpose |
|---|---|---|---|
| Identity | `NotificationPreferenceQueryPort` (implemented by Identity) | — | Read the account's category notification preferences. |
| Identity | `RecipientResolverPort` (implemented by Identity) | — | Resolve email/SMS/IN_APP recipients. |
| Notification itself | `DeviceTokenPersistencePort` / `RecipientResolver` | — | Resolve push device tokens. |
| Catalog | `MerchantFollowerQueryPort` | — | Expand a merchant follower notification to follower user IDs in batches. |
| Catalog | `MerchantQueryPort` | — | Resolve merchant owner for inventory/shipping notifications. |
| Ordering | `OrderQueryPort` | — | Resolve the buyer when a shipping event lacks a user ID. |
| SMTP | `SmtpEmailSender` / `LoggingEmailSender` | — | Deliver email through configured SMTP or log locally. |
| Twilio | `TwilioSmsSender` / `LoggingSmsSender` | — | Deliver SMS through Twilio Messaging or log locally. |
| Push logging | `LoggingPushSender` | — | Log push deliveries; no external push provider is wired in the current source. |
| STOMP | `NotificationRealtimePort` (`StompNotificationRealtimeAdapter`) | — | Publish newly created in-app notifications to connected clients. |
| Browser/API consumer | WebSocket/HTTP | Notification events/records | Expose inbox updates and notification history. |

## Configuration and background work

`modules/notification/src/main/resources/application-notification.yml` defines:

| YAML group | What it configures |
|---|---|
| `spring.mail` | SMTP host/port/auth/startTLS and connect/read/write timeouts. `management.health.mail.enabled=false` keeps mail health from taking down overall health. |
| `notification.channels.*` | Enable/disable email, SMS, push and in-app channels. |
| `notification.defaults` | Default locale (`vi-VN`) and fallback English locale (`en-US`). |
| `notification.rate-limit` | Enable flag and per-channel per-minute limits. |
| `notification.email` | Provider (`logging` or `smtp`), sender address and default subject. |
| `notification.sms` | Provider (`logging` or `twilio`) and Twilio account SID, auth token and from number. |
| `notification.push` | Provider (`logging`) and VAPID web-push public key. |
| `notification.recipient` | Recipient provider (`identity` default). |
| `notification.retry` | Enable flag, sweep delay (default 30 s) and batch size (default 100). |

`NotificationRetryScheduler` runs on the configured fixed delay with ShedLock
and is enabled by default. Notifications contain sensitive OTP/token/message
content; logs must not include full message bodies, OTPs or unnecessary personal
data.

## Tests

Tests live under `modules/notification/src/test`. Coverage is concentrated in
these areas:

| Area | Representative tests | What is covered |
|---|---|---|
| Dispatch and templates | `NotificationDispatchServiceTest`, `NotificationTemplateRenderTest`, `NotificationTemplateTest`, `NotificationChannelPropertiesTest`, `SpringNotificationChannelPolicyTest`, `SpringNotificationDefaultsPolicyTest` | Per-channel pending row creation, global/subscription/account preference filtering, default and request-locale resolution, cart/chat category handling, missing-template skips, direct/custom dispatch rejection, chat dedupe/refresh, sent/failed/unknown status transitions and ownership. |
| Delivery orchestration | `NotificationDeliveryOrchestratorTest`, `ChannelSenderTest`, `TwilioSmsSenderTest`, `IdentityBackedRecipientResolverTest`, `StompNotificationRealtimeAdapterTest` | Enqueue without provider I/O, async delivery after one item fails, disabled channel behavior, attempt claiming/concurrent delivery, sender failure vs ambiguous exception handling, rate-limited pending state, push fan-out, retry on enabled channels only, recipient resolution and STOMP publishing. |
| Event listeners | `ShippingEventListenerTest`, `ProductBackInStockListenerTest`, `MerchantFollowerEventListenerTest` | Delivery-failure/return recipient resolution and context mapping, back-in-stock notification context and merchant-follower fan-out/batching. |
| Subscriptions, devices and analytics | `NotificationSubscriptionServiceTest`, `NotificationSubscriptionTest`, `NotificationSubscriptionSnapshotTest`, `DeviceTokenTest`, `NotificationAnalyticsServiceTest`, `NotificationPersistenceAdapterTest`, `NotificationTest` | Subscription settings, category/channel toggles, device-token registration/removal, analytics summaries, entity mapping and domain invariants. |
| REST controllers | `NotificationControllerWebTest`, `NotificationSubscriptionControllerWebTest`, `NotificationAnalyticsControllerWebTest` | Request validation, current-user plumbing, response envelopes, limit bounds, role checks and error mapping for dispatch, inbox, subscriptions, devices and analytics. |
