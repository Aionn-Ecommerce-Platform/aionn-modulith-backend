# 01. Identity

**Gradle module:** `:modules:identity`

## Boundary

Identity is the platform's identity and account-lifecycle boundary. It answers
who a user or agent is, whether their account is active, which roles and
credentials they hold, and whether identity-related checks (MFA, consent or KYC)
are complete.

Identity owns user records, credentials, sessions, roles, addresses,
preferences, consent, KYC, MFA, agent identities, feedback, legal documents,
geographic reference data and privacy requests. It does **not** own merchant
profiles, products, orders or payment records. Other modules request identity
facts through `shared/contracts`; they must not query Identity tables or depend
on its persistence entities.

```mermaid
flowchart TB
    Client[Browser / service client] --> REST[Identity REST adapters]
    REST --> App[Identity application services]

    subgraph Storage[Module-owned storage]
        PG[(Identity tables<br/>PostgreSQL)]
        Redis[(Registration OTPs<br/>refresh tokens, rate limits)]
    end

    subgraph External[External dependencies]
        Notify[Notification module]
        KYC[Shufti KYC verification]
        Media[Cloudinary<br/>avatars and KYC documents]
    end

    subgraph Contracts[Shared contracts]
        Shared[Roles, support, account contracts]
    end

    App --> PG
    App --> Redis
    App --> Notify
    App --> KYC
    App --> Media
    App --> Shared
```

## Main flows

### Phone registration

`RegistrationService` coordinates a phone-based registration session:

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant API as Registration API
    participant Service as RegistrationService
    participant Guard as Captcha / rate limits
    participant Redis as Registration session store
    participant Notify as Notification module
    participant NDB as Notification records
    participant Twilio as Twilio SMS sender
    participant DB as Identity database

    User->>API: initiate(phone, captcha)
    API->>Service: InitiateRegistrationCommand
    Service->>Guard: validate captcha, IP and phone limits
    Service->>DB: check phone uniqueness
    Service->>Redis: save OTP session + expiry
    Service->>Notify: enqueue registration OTP
    Notify->>NDB: persist PENDING notification
    Notify-)Twilio: send SMS asynchronously
    Twilio-->>Notify: provider result
    Service-->>API: registration session result
    API-->>User: regId, cooldown, expiry
    User->>API: verify OTP
    API->>Service: verifyOtp(regId, code)
    Service->>Redis: check code / attempts / expiry
    Service-->>API: verification token
    API-->>User: verification token
    User->>API: complete(regId, token, credentials)
    API->>Service: complete registration
    Service->>Redis: acquire phone lock and consume session
    Service->>DB: create user + auth session
    Service-->>API: auth result
    API-->>User: access + refresh tokens
```

The flow normalizes phone numbers to E.164, checks uniqueness and applies both
IP- and phone-scoped rate limits. Verification sessions, resend cooldown and OTP
attempts are stored in Redis. Completion uses a phone-scoped lock and database
uniqueness constraints to handle concurrent registrations safely.

Resending rotates the OTP and expiry and resets the verification-attempt counter.

### Authentication and account security

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant API as Auth API
    participant Auth as AuthService
    participant Store as User / session store
    participant Redis as Refresh-token store
    participant JWT as Access-token issuer

    User->>API: login(identity, password, optional MFA)
    API->>Auth: LoginCommand
    Auth->>Store: rate-limit + load account/security state
    Auth->>Auth: verify password, active status, lockout
    opt MFA enabled
        Auth->>Auth: verify TOTP or one-time backup code
    end
    Auth->>Store: create persistent auth session
    Auth->>JWT: issue short-lived access token
    Auth->>Redis: store refresh-token hash with TTL
    Auth-->>API: login result
    API-->>User: access token + refresh token
```

`AuthService` also handles Google/social login, refresh-token rotation, session
listing/revocation, logout and logout-all. Password failures and rate limits are
tracked per identity/IP. MFA uses TOTP, hashed backup codes and a Redis replay
guard. Roles include `BUYER`, `MERCHANT`, `CARRIER`, `AI_AGENT`, `CS_ADMIN` and
`SYSTEM_ADMIN`.

### KYC

The configured KYC provider is Shufti (`identity.kyc.provider`, default
`SHUFTI`), which manages verification and final decisions. The user starts a
verification session and completes the check with Shufti; a signed Shufti
webhook updates the profile. Admin routes provide queue/detail/analytics and
in-review/approve/reject endpoints. With Shufti selected, the service rejects
manual status changes.

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant API as Identity KYC API
    participant UseCase as CreateKycUseCase
    participant KYC as KycService
    participant Shufti as Shufti
    participant DB as Identity database

    User->>API: create KYC profile
    API->>UseCase: CreateKycCommand
    UseCase->>KYC: plan profile creation
    UseCase->>Shufti: create applicant
    Shufti-->>UseCase: applicant reference
    UseCase->>KYC: persist provider-managed profile
    KYC->>DB: save profile and applicant reference
    User->>API: request verification session
    API->>KYC: generateVerificationSession
    KYC->>Shufti: create verification session
    Shufti-->>KYC: verification URL
    KYC-->>API: session result
    API-->>User: verification URL
    User->>Shufti: complete verification
    Shufti->>API: signed review webhook
    API->>KYC: verify signature and apply review
    KYC->>DB: update provider review status
```

KYC documents are private: responses use short-lived signed download URLs.
Provider operations use `ExternalKycVerificationPort`; webhook signatures are
checked before review data is applied.

### Consent, deletion and data export

Consent records reference versioned legal documents. Account deletion requires
password confirmation, MFA when enabled, and no open orders. The user can cancel
the request during the configured grace period (default 30 days).

```mermaid
stateDiagram-v2
    [*] --> PENDING: request deletion
    PENDING --> CANCELLED: cancel during grace period
    PENDING --> COMPLETED: deletion worker after grace period
    COMPLETED --> [*]
    CANCELLED --> [*]
```

The deletion worker tombstones the user record, removes associated personal and
KYC records, anonymizes retained security-audit details and preserves the opaque
user ID for historical business records. Data exports follow a separate asynchronous
`REQUESTED -> PROCESSING -> COMPLETED/FAILED` lifecycle; clients poll the
request status.

## Architecture Decision Records (ADRs)

The following summarizes the accepted architectural decisions for Identity and
the constraints each one protects:

| Status | Decision | Rationale / consequence |
|---|---|---|
| Accepted | Identity is the sole owner of user credentials, sessions and roles. | Other modules need identity facts but must not become alternate writers or read Identity's private tables. Cross-module access stays behind contracts. |
| Accepted | Registration OTP is generated and verified by the backend. | The backend owns expiry, resend cooldown, rate limits and attempt limits. Delivery is delegated through `IdentityNotificationPort`; clients never choose the code. |
| Accepted | Access tokens are short-lived; refresh tokens are opaque, rotated and revocable. | Persistent auth sessions provide the account/session lifecycle; Redis stores only hashed refresh-token identifiers and supports one-time consumption/revocation. |
| Accepted | MFA uses TOTP with one-time backup codes. | TOTP secrets are protected at rest, backup codes are hashed, and a replay guard prevents reuse of a valid code. |
| Accepted | Shufti is the only supported KYC provider and owns final decisions. | Provider callbacks and status refreshes update the profile; administrators inspect the resulting status. |
| Accepted | Account deletion is delayed and anonymizes rather than erases every reference. | A grace period permits cancellation; historical commerce records can retain an opaque user ID without retaining direct identity data. |

## API surface

Main API route groups:

| Route group | Purpose |
|---|---|
| `/api/v1/registrations` | Initiate, verify, complete and resend phone registration OTP |
| `/api/v1/auth`, `/api/v1/auth/social-links` | Login, social login/linking, CSRF, refresh and sessions |
| `/api/v1/users/me` | Profile, email/phone verification and change, deletion, data export |
| `/api/v1/addresses`, `/api/v1/geography` | User addresses and geographic reference data |
| `/api/v1/preferences` | General, notification and AI-privacy preferences |
| `/api/v1/security` | Password reset/change, MFA, security audit |
| `/api/v1/kyc`, `/api/v1/kyc/webhooks/shufti`, `/api/v1/admin/kyc` | User KYC session/status, Shufti webhook; admin queue, analytics and review/decision endpoints |
| `/api/v1/consents`, `/api/v1/legal-documents` | Consent and versioned legal documents |
| `/api/v1/agent-identities` | Agent credentials, permissions and audit history |
| `/api/v1/feedbacks`, `/api/v1/admin/feedbacks` | Submit/manage feedback and view feedback analytics |
| `/api/v1/admin/users` | User administration, analytics and role/status management |
| `/api/v1/media/upload-signatures` | Signed upload parameters for avatar and return-evidence media |

Admin routes enforce `SYSTEM_ADMIN` or `CS_ADMIN` as appropriate; sensitive role
changes require `SYSTEM_ADMIN`. User KYC and profile operations are scoped to
the authenticated owner. With the managed Shufti provider selected, admin KYC
status-changing endpoints reject manual decisions.

## Identity data model

The ER diagram uses the schema's table names and shows declared foreign-key
relationships.

```mermaid
erDiagram
    users ||--o{ user_roles : has
    users ||--o{ auth_sessions : opens
    users ||--o{ social_accounts : links
    users ||--o{ kyc_profiles : submits
    kyc_profiles ||--o{ kyc_documents : contains
    users ||--o{ backup_codes : owns
    users ||--o{ security_audits : generates
    users ||--o{ user_consents : records
    users ||--o| user_preferences : configures
    users ||--o{ agent_identities : owns
    users ||--o{ account_deletion_requests : requests
    users ||--o{ data_export_requests : requests
    users ||--o{ user_addresses : saves
    countries ||--o{ provinces : contains
    provinces ||--o{ districts : contains
    districts ||--o{ wards : contains

    users {
        varchar user_id PK
        varchar email
        varchar phone
        varchar username
        varchar status
        boolean mfa_enabled
        timestamptz deleted_at
    }
    user_roles {
        varchar user_id PK, FK
        varchar role PK
    }
    auth_sessions {
        varchar session_id PK
        varchar user_id FK
        varchar status
        timestamptz expires_at
    }
    social_accounts {
        varchar social_account_id PK
        varchar user_id FK
        varchar provider
        varchar provider_user_id
    }
    kyc_profiles {
        varchar kyc_id PK
        varchar user_id FK
        varchar status
        varchar provider
        varchar provider_applicant_id
    }
    kyc_documents {
        varchar document_id PK
        varchar kyc_id FK
        varchar document_type
        varchar public_id
    }
    backup_codes {
        varchar backup_code_id PK
        varchar user_id FK
        varchar code_hash
        timestamptz used_at
    }
    security_audits {
        varchar audit_id PK
        varchar user_id FK
        varchar event_type
        timestamptz timestamp
    }
    user_consents {
        varchar consent_id PK
        varchar user_id FK
        varchar consent_type
        varchar version
    }
    user_preferences {
        varchar user_id PK, FK
        varchar language
        varchar currency
        jsonb notification_settings
    }
    agent_identities {
        varchar agent_id PK
        varchar owner_id FK
        varchar key_hash
        jsonb permissions
    }
    account_deletion_requests {
        varchar deletion_request_id PK
        varchar user_id FK
        varchar status
        timestamptz scheduled_deletion_at
    }
    data_export_requests {
        varchar export_request_id PK
        varchar user_id FK
        varchar status
        timestamptz completed_at
    }
    user_addresses {
        varchar address_id PK
        varchar user_id FK
        varchar province_code
        varchar district_code
        varchar ward_code
    }
    countries {
        varchar code PK
        varchar name
    }
    provinces {
        varchar code PK
        varchar country_code FK
        varchar name
    }
    districts {
        varchar code PK
        varchar province_code FK
        varchar name
    }
    wards {
        varchar code PK
        varchar district_code FK
        varchar name
    }
    user_feedbacks {
        varchar feedback_id PK
        varchar user_id
        varchar status
    }
    legal_documents {
        varchar document_id PK
        varchar document_type
        varchar locale
    }
```

| Table | What it stores and how it relates |
|---|---|
| `users` | Root account record: login identifiers, password hash, verification state, MFA state, lockout state and soft-deletion timestamp. `user_id` is the PK. Active email, phone and username values have partial unique indexes. |
| `user_roles` | Roles assigned to a user. Composite PK: `(user_id, role)`; `user_id` references `users.user_id`. |
| `auth_sessions` | User login sessions, client metadata, status and expiry/activity timestamps. `session_id` is the PK; `user_id` references `users.user_id`. |
| `social_accounts` | External login identities linked to a user. `social_account_id` is the PK; `(provider, provider_user_id)` is unique; `user_id` references `users.user_id`. |
| `kyc_profiles` | KYC case, review state and external-provider references/results for a user. `kyc_id` is the PK; `user_id` references `users.user_id`. A non-null `provider_applicant_id` is unique. |
| `kyc_documents` | Document metadata and storage reference for a KYC case. `document_id` is the PK; `kyc_id` references `kyc_profiles.kyc_id`. |
| `backup_codes` | Hashed MFA recovery codes and usage timestamps. `backup_code_id` is the PK; `code_hash` is unique; `user_id` references `users.user_id`. |
| `security_audits` | Security events with description, IP/device metadata and timestamp. `audit_id` is the PK; `user_id` references `users.user_id`. |
| `user_consents` | A user's consent type/version, agreement/revocation timestamps and IP address. `consent_id` is the PK; `user_id` references `users.user_id`. |
| `user_preferences` | Language, currency, timezone, theme, notification settings and AI privacy settings. `user_id` is both the PK and an FK to `users.user_id`, so there is at most one row per user. |
| `agent_identities` | Agent credentials owned by a user, including key hash, permissions, status and expiry. `agent_id` is the PK; `owner_id` references `users.user_id`. |
| `account_deletion_requests` | Deletion request status and requested/scheduled/cancelled/completed timestamps. `deletion_request_id` is the PK; `user_id` references `users.user_id`. |
| `data_export_requests` | Export job status, request/completion timestamps and generated file URL. `export_request_id` is the PK; `user_id` references `users.user_id`. |
| `user_addresses` | Saved contact and delivery-address snapshot, including geographic codes and names. `address_id` is the PK; `user_id` references `users.user_id`. Geography code columns have no FK to the reference tables. |
| `countries` | Country reference data, including display names, phone code and active flag. `code` is the PK; `name` is unique. |
| `provinces` | Province reference data. `code` is the PK; `country_code` references `countries.code`. |
| `districts` | District reference data. `code` is the PK; `province_code` references `provinces.code`. |
| `wards` | Ward reference data. `code` is the PK; `district_code` references `districts.code`. |
| `user_feedbacks` | Feedback content, category, rating, status and admin response/handling metadata. `feedback_id` is the PK; `user_id` is optional and has no FK. |
| `legal_documents` | Localized legal-document content and version. `document_id` is the PK; `(document_type, locale)` is unique. |

## Ports and events

The component view separates contracts Identity **provides** to other modules
from the notification and KYC services it **uses**:

```mermaid
flowchart LR
    Clients[Other modules]
    Contracts[Shared contracts<br/>ports and event types]

    subgraph Identity[Identity module]
        InAdapters[Contract adapters<br/>roles, KYC status, agent credentials,<br/>user/profile/address lookups]
        App[Identity application services]
        OutPublisher[IdentityIntegrationEventPublisher]
        Store[(Identity persistence)]
    end

    subgraph Notification[Notification module]
        NotifAdapter[IdentityNotificationAdapter]
        Delivery[Persisted notification<br/>async delivery]
        EventListener[IdentityEventListener]
    end
    RecommendationListener[Recommendation<br/>AccountLifecycleListener]

    KycAdapter[Shufti KYC adapter]
    Shufti[Shufti]
    SharedPublisher[Shared integration-event publisher<br/>outbox and dispatcher]

    Clients -->|call provided ports| Contracts
    Contracts --> InAdapters
    InAdapters --> App
    App <--> Store

    App -->|IdentityNotificationPort| Contracts
    Contracts --> NotifAdapter
    NotifAdapter --> Delivery
    App -->|ExternalKycVerificationPort| KycAdapter
    KycAdapter --> Shufti

    App --> OutPublisher
    OutPublisher -->|identity event contracts| Contracts
    OutPublisher --> SharedPublisher
    SharedPublisher --> EventListener
    EventListener -->|password, email, phone events| Delivery
    SharedPublisher -->|AccountDeleted| RecommendationListener
```

### Inbound ports

| Caller | Inbound port | Inbound integration event | Purpose |
|---|---|---|---|
| Catalog | `UserRoleCommandPort` | — | Assign an Identity-owned role. |
| UCP Commerce API | `UserRoleQueryPort` | — | Check an Identity-owned role. |
| Catalog | `KycVerificationPort` | — | Check whether the user has approved KYC. |
| UCP Commerce API | `AgentCredentialPort` | — | Authenticate an agent key and return its permissions. |
| Chat | `AccessTokenVerifierPort` | — | Verify an access token. |
| Chat | `SupportAgentQueryPort` | — | Find active support agents. |
| Catalog, Chat | `UserProfileLookupPort` | — | Look up user profile summaries. |
| Catalog, Shipping, UCP Commerce API | `AddressLookupPort` | — | Resolve geographic address codes/names. |
| Notification | `NotificationPreferenceQueryPort` | — | Read notification preferences. |
| Notification | `RecipientResolverPort` | — | Resolve a user's email/SMS destination. |

### Outbound ports and events

| Destination | Outbound port | Outbound event | Operation / effect |
|---|---|---|---|
| Notification | `IdentityNotificationPort` | — | Calls `sendRegistrationOtp`, `sendEmailOtp` or `sendPhoneOtp`; Notification persists the message and schedules async delivery. |
| Shufti | `ExternalKycVerificationPort` | — | `ShuftiKycVerificationAdapter` calls Shufti for applicant/session/review operations and verifies webhook signatures. |
| Shared event publisher → Notification | `IdentityIntegrationEventPublisherPort` | `PasswordResetRequestedIntegrationEvent` | Notification queues the password-reset message. |
| Shared event publisher → Notification | `IdentityIntegrationEventPublisherPort` | `PasswordChangedIntegrationEvent` | Notification queues the password-changed security message. |
| Shared event publisher → Notification | `IdentityIntegrationEventPublisherPort` | `EmailChangedIntegrationEvent` | Notification queues the email-change security message. |
| Shared event publisher → Notification | `IdentityIntegrationEventPublisherPort` | `PhoneChangedIntegrationEvent` | Notification queues the phone-change security message. |
| Shared event publisher → Recommendation | `IdentityIntegrationEventPublisherPort` | `AccountDeletedIntegrationEvent` | Recommendation erases the user's behavioral data after deletion completes. |

## Configuration and background work

`modules/identity/src/main/resources/application-identity.yml` defines Identity
settings. Values use `${ENVIRONMENT_VARIABLE:default}` syntax: the environment
variable overrides the default shown after the colon.

| YAML group | What it configures |
|---|---|
| `identity.registration` | Registration OTP expiry, resend cooldown, verification attempts, session lifetime, CAPTCHA provider and IP/phone rate limits. `expose-otp-in-response` defaults to `false`. |
| `identity.auth` | Login lockout and rate limits, password-reset limits, session retention, cookie policy and Google social-login settings. |
| `identity.jwt` | Token issuer, signing secret and access-token lifetime. |
| `identity.mfa` | MFA issuer, secret-encryption key and backup-code count/length. |
| `identity.kyc` | KYC provider and Shufti endpoint, credentials, callback/redirect URLs, sandbox mode and verification-session lifetime. |
| `identity.media` | Media provider and Cloudinary folders for avatars and KYC documents. |
| `identity.account` | Account-verification OTP policy and deletion grace period/batch size. |
| `identity.data-export` | Export worker polling delay and batch size. |
| `identity.address`, `identity.agent` | Maximum saved addresses; agent-key lifetime and audit-log limit. |
| `identity.cache.geography` | Geography cache TTLs and L1 capacity. |

Scheduled work is declared in these classes:

| Scheduler | Schedule | Purpose |
|---|---|---|
| `AuthSessionCleanupScheduler` | Daily, 03:17 server time | Purges idle sessions; retention uses `identity.auth.session.retention-days`. |
| `AccountDeletionScheduler` | Daily, 03:23 server time | Processes deletions after the configured grace period. |
| `LegacyKycCleanupScheduler` | Daily, 03:41 server time by default | Removes legacy KYC data; override with `identity.kyc.legacy-cleanup-cron`. |
| `DataExportScheduler` | 5-second fixed delay by default | Processes requested exports; interval and batch size use `identity.data-export.delay-ms` and `identity.data-export.batch-size`. |

## Tests

Tests live under `modules/identity/src/test`. Coverage is concentrated in these
areas:

| Area | Representative tests | What is covered |
|---|---|---|
| Phone registration and OTP | `RegistrationServiceTest`, `RegistrationControllerWebTest`, `RegistrationVerificationSessionTest`, `RegistrationOtpTest`, Redis/in-memory session stores, rate limiters, lock manager, CAPTCHA validators | E.164 normalization, CAPTCHA before persistence, phone uniqueness, IP/phone limits, OTP generation/expiry/resend rotation, attempt budget, idempotent verify, lock release, session expiry and notification dispatch. |
| Login, sessions and tokens | `AuthServiceTest`, `PasswordResetServiceTest`, `BearerAuthenticationFilterTest`, `AccessTokenIssuerAdapterTest`, `RedisRefreshTokenStoreTest`, `RedisTokenBlacklistTest`, `IdentityUserDetailsServiceTest` | Lockout and login rate limits, social signup/login/linking, session creation/revocation/logout-all, refresh-token rotation/reuse family revocation, expired/revoked/suspended-session rejection, JWT signature/issuer/expiry checks, blacklist fail-closed behavior. |
| MFA | `MfaServiceTest`, `DefaultTotpManagerTest`, `RedisTotpReplayGuardAdapterTest`, `MfaSecretCipherTest`, `SecurityControllerWebTest` | TOTP setup/enable/disable, invalid and replayed codes, backup-code regeneration and one-time use, secret encryption and controller validation. |
| KYC and private media | `KycServiceTest`, `ShuftiKycVerificationAdapterTest`, `CloudinaryKycDocumentUrlProviderTest`, `CloudinaryKycDocumentStorageAdapterTest`, `CloudinaryMediaUploadSignatureProviderTest` | Document-type normalization, Shufti-only provider policy, provider-managed profile restrictions, admin manual-decision rejection, verification URL caching, webhook signature/reference/review handling, signed document URLs, asset ownership/delete fallbacks and upload signatures. |
| Profile, account and preferences | `AccountManagementServiceTest`, `ProfileServiceTest`, `PreferenceServiceTest`, `AddressServiceTest`, `ConsentServiceTest` | Email/phone OTP verification and change, session revocation and events, uniqueness races, account-deletion password/MFA/open-order checks, export request state, address default/delete/limit rules, consent version rejection and preference defaults. |
| Agents, admin, feedback and analytics | `AgentServiceTest`, `AdminUserServiceTest`, `FeedbackServiceTest`, `IdentityAnalyticsServiceTest` | Agent key shown once, permission validation, suspend/revoke/audit, role/staff separation, admin self-change/status restrictions, feedback transitions and analytics delegation. |
| Deletion, export and cleanup workers | `AccountDeletionProcessorTest`, `AccountDeletionSchedulerTest`, `AuthSessionCleanupSchedulerTest`, `LegacyKycCleanupSchedulerTest`, `DataExportProcessingServiceTest`, `DataExportRequestTest` | Tombstoning and owned-data cleanup, KYC asset deletion ordering and abort behavior, Redis failure not rolling back completed deletion, deletion event publication, retention-based session purge, legacy KYC cleanup and export batch failure isolation. |
| REST controllers | `*ControllerWebTest` classes under `adapter/rest/controller` | Request validation, response envelopes, authentication/role/ownership checks and error mapping for auth, registration, users, security, KYC/admin KYC, addresses, geography, consent, agents, feedback, media, social and preferences. |
| Persistence, integration adapters and config | Persistence adapter/mapper tests, `Identity*AdapterTest`, `IdentityIntegrationEventPublisherTest`, policy/property tests, config/bootstrap tests | Entity/domain mapping and optimistic versions, repository behavior, shared-contract DTO/event adapters, recipient/profile/address/KYC/agent lookups, integration event construction, property binding/defaults and bootstrap-admin creation. |

Most tests are unit or standalone web-slice tests with mocked repositories and
provider clients; they verify module behavior and boundary contracts rather
than live PostgreSQL, Redis, Shufti or Cloudinary integration.
