# 10. Chat

**Gradle module:** `:modules:chat`

## Boundary

Chat owns buyer-to-merchant conversations, buyer support conversations,
messages, read/delivery/recall state, participant blocking, merchant auto-reply
configuration, presence and chat media signatures. Merchant ownership, support
agents, user profiles and access-token verification come from shared contracts.

```mermaid
flowchart TB
    Clients[Buyer / merchant / support] --> Transport[Chat REST adapters and STOMP /ws/chat]
    Transport --> App[Chat application services]

    subgraph Storage[Module-owned storage]
        DB[(Chat PostgreSQL)]
        Presence[(Redis presence store)]
    end

    subgraph Ports[Provider ports]
        CatalogIdentity[Catalog / Identity ports]
        Cloudinary[Cloudinary media-signature port]
    end

    subgraph Shared[Shared contracts]
        Contracts[Chat contract and integration events<br/>merchant stats, message notifications]
    end

    App --> DB
    App --> Presence
    App --> CatalogIdentity
    App --> Cloudinary
    App --> Contracts
```

## Main flows

### Conversations

```mermaid
sequenceDiagram
    actor User
    participant API as Chat API
    participant Conv as ConversationService
    participant Resolver as ChatParticipantResolver
    participant Catalog as MerchantQueryPort
    participant Identity as SupportAgentQueryPort
    participant DB as Chat database

    User->>API: start buyer-merchant conversation
    API->>Conv: StartConversation
    Conv->>DB: find existing buyer/merchant pair
    alt existing
        Conv-->>API: existing conversation
    else new
        Conv->>Catalog: require merchant owner
        Conv->>DB: save conversation with participants
        Conv-->>API: new conversation
    end

    User->>API: start support conversation
    API->>Conv: StartSupportConversation
    Conv->>Identity: find active support agents
    Conv->>DB: save support conversation and participant list
    Conv-->>API: support conversation
```

Buyer/merchant conversations are unique by `(buyer_id, merchant_id)`. A support
conversation uses a reserved merchant peer ID and joins currently active support
agents as participants. Merchant-owner IDs are resolved to the merchant
participant ID when a merchant owner acts in a conversation.

### Messaging

`MessageService.persistSend` validates the sender is a participant and checks
blocks in both directions before persisting a message. It updates conversation
preview/last-message fields and publishes internal domain events.
`ChatRealtimeOrchestrator` then broadcasts the message to recipients. A buyer
message outside the merchant's configured working hours can trigger a persisted
`SYSTEM` away reply from the merchant participant.

```mermaid
sequenceDiagram
    participant Sender
    participant API as Chat API
    participant Msg as MessageService
    participant DB as Chat database
    participant Realtime as STOMP broadcaster
    participant Events as MessageSent listener
    participant Notify as Notification

    Sender->>API: send message
    API->>Msg: validate participant and blocks
    Msg->>DB: save message and conversation preview
    API->>Realtime: broadcast to online recipients
    Msg->>Events: internal MessageSent event
    Events->>Events: resolve offline recipients via presence
    Events->>Notify: MessageSentIntegrationEvent per offline recipient
```

Message read, delivered, recall and typing operations all resolve the caller to
a participant before changing state. Recall is bounded by
`chat.message.recall-window-seconds`.

### Realtime transport and authorization

STOMP endpoint: `/ws/chat` with SockJS. Clients send a bearer token in the STOMP
`CONNECT` `Authorization` header; `AuthInterceptor` verifies it through
`AccessTokenVerifierPort` and attaches the user principal. `SubscribeAclInterceptor`
allows `/topic/conversations/{conversationId}` subscriptions only when the
authenticated principal resolves to a conversation participant.

- Outbound user messages: `/user/queue/messages`.
- Conversation typing/read/recall updates: `/topic/conversations/{conversationId}`.
- Application destinations use the `/app` prefix.
- Presence is tracked per STOMP session in Redis, with TTL and a periodic refresh.
- The realtime provider is STOMP when `chat.realtime.provider=stomp`.

## API surface

| Route group | Purpose |
|---|---|
| `/api/v1/chat/conversations` | Start buyer/merchant or support conversations; list/read/admin list; unread counts; archive/unarchive; support join; mark read. |
| `/api/v1/chat/conversations/{id}/messages` | Send and list messages. |
| `/api/v1/chat/conversations/{id}/typing` | Update typing state. |
| `/api/v1/chat/messages/{id}` | Mark delivered, mark read or recall a message. |
| `/api/v1/chat/blocks` | Block, unblock and list active blocks. |
| `/api/v1/chat/merchants/{merchantId}/auto-reply` | Merchant owner auto-reply configuration. |
| `/api/v1/chat/media/upload-signatures/image` | Signed chat image upload. |
| `/api/v1/presence/users/{userId}` | Public online state and last-seen timestamp. |
| `/ws/chat` | STOMP over SockJS. |

User operations require authentication and participant checks. Admin
conversation listing requires `SYSTEM_ADMIN` or `CS_ADMIN`. Merchant auto-reply
requires ownership of the merchant.

## Data model

`V10.0__init_chat_schema.sql` creates four tables. The schema declares no foreign
keys; user, merchant, conversation, message and media identifiers are stored as
values/JSON.

```mermaid
erDiagram
    chat_conversations {
        varchar conversation_id PK
        varchar buyer_id
        varchar merchant_id
        jsonb participants
        varchar last_message_id
        varchar last_message_preview
        timestamptz last_message_at
        boolean is_archived
    }
    chat_messages {
        varchar message_id PK
        varchar conversation_id
        varchar sender_id
        varchar sender_role
        varchar type
        text body
        jsonb delivered_to
        jsonb read_by
        boolean is_recalled
    }
    chat_user_blocks {
        varchar block_id PK
        varchar blocker_id
        varchar blocked_id
        boolean is_active
    }
    chat_merchant_auto_replies {
        varchar merchant_id PK
        boolean is_enabled
        text greeting
        text away_message
        time working_hour_start
        time working_hour_end
        jsonb working_days
    }
```

| Table | What it stores and key relationships |
|---|---|
| `chat_conversations` | Buyer/merchant pair, JSON participants, last-message preview/sender/time, archive state and per-participant archive list. `conversation_id` is the PK; `(buyer_id, merchant_id)` is unique. |
| `chat_messages` | Conversation message with sender/role/type, body/metadata, delivery/read recipient lists, recall flag and timestamps. `message_id` is the PK; indexes support conversation timeline and sender queries. No FK to conversation. |
| `chat_user_blocks` | Active/blocked pair, reason and lifecycle. `block_id` is the PK; partial unique index allows one active block per `(blocker_id, blocked_id)`. |
| `chat_merchant_auto_replies` | One auto-reply configuration per merchant: enable flag, greeting, away message, working hours/days and timezone. `merchant_id` is the PK. |

## Ports and events

### Inbound ports and events

| Caller | Inbound port | Inbound event | Purpose |
|---|---|---|---|
| Catalog | `MerchantChatStatsPort` | — | Read merchant response statistics for storefront stats. |
| Browser/STOMP | — | STOMP session connected/disconnected | Maintain Redis presence. |
| Chat itself | — | Internal `ChatEvents.MessageSent` | Decide which offline recipients need a notification event. |

Chat has no inbound shared integration event in the current codebase.

### Outbound ports and events

| Destination | Outbound port / publisher | Outbound event | Purpose |
|---|---|---|---|
| Catalog | `MerchantQueryPort` | — | Resolve merchant existence/ownership and merchant-to-owner mappings. |
| Identity | `SupportAgentQueryPort` | — | Add active support agents to a support conversation. |
| Identity | `UserProfileLookupPort` | — | Resolve sender display names. |
| Identity | `AccessTokenVerifierPort` | — | Authenticate STOMP `CONNECT` tokens. |
| Cloudinary | `ChatMediaUploadSignatureProviderPort` | — | Sign chat image uploads. |
| Redis | `PresenceTracker` | — | Track online sessions and last-seen time. |
| STOMP | `RealtimeBroadcaster` | — | Broadcast messages, typing, read receipts and recall updates. |
| Notification | `IntegrationEventPublisher` | `MessageSentIntegrationEvent` | Create/refresh in-app chat notifications for offline recipients. |

## Configuration and background work

`modules/chat/src/main/resources/application-chat.yml` defines:

| YAML group | What it configures |
|---|---|
| `chat.websocket` | Allowed origins, SockJS `/ws/chat`, client/server heartbeat intervals. |
| `chat.realtime` | Realtime provider (`stomp`). |
| `chat.presence` | Presence provider (`redis`), session TTL (300 s) and refresh interval (60 s). |
| `chat.conversation` | List default/max limits and unread scan limit. |
| `chat.auto-reply` | Default working hours/days and timezone. |
| `chat.message` | Max message length, recall window and list limits. |
| `chat.media` | Media provider, Cloudinary folder, allowed formats and max file size. |

`RedisPresenceTracker` runs a scheduled refresh every
`chat.presence.refresh-ms` to repair expired Redis keys for long-lived STOMP
sessions. There is no other chat background worker.

## Tests

Tests live under `modules/chat/src/test`. Coverage is concentrated in these
areas:

| Area | Representative tests | What is covered |
|---|---|---|
| Conversations, messages, blocks and auto-reply | `ConversationServiceTest`, `ConversationTest`, `MessageServiceTest`, `MessageTest`, `ChatParticipantResolverTest`, `ChatPolicyTest`, `UserBlockServiceTest`, `UserBlockTest`, `AutoReplyServiceTest`, `MerchantAutoReplyTest`, `ChatDomainSystemClockTest` | Existing conversation reuse, support-agent joining, merchant-owner resolution, participant checks, unread/read windows, message types/payload metadata, delivered/read/recall rules, bidirectional blocking, archive/unarchive and auto-reply working-hours behavior. |
| Realtime, presence and notification events | `ChatRealtimeOrchestratorTest`, `RealtimeBroadcasterTest`, `ChatSessionListenerTest`, `ChatStompControllerTest`, `PresenceTrackerTest`, `MessageSentListenerTest` | Send/recall/typing/read broadcast orchestration, STOMP transport/controller mapping, online/offline session tracking and presence refresh, offline-recipient filtering and `MessageSentIntegrationEvent` payload/recipient behavior. |
| Media | `CloudinaryChatMediaUploadSignatureProviderTest`, `ChatMediaControllerWebTest` | Signed upload folder/format/size rules and controller principal/response behavior. |
| REST controllers | `ChatConversationControllerWebTest`, `ChatMessageControllerWebTest`, `AutoReplyControllerWebTest`, `PresenceControllerWebTest`, `UserBlockControllerWebTest` | Request validation, current-user/principal plumbing, role/ownership errors, response envelopes, public presence behavior and not-found/forbidden mapping. |
| Persistence and domain policies | Conversation, message, block, auto-reply persistence adapter tests and `ChatPolicyTest` | Entity/domain mapping and message/conversation policy bounds. |
