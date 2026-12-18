# 05. Payment

**Gradle module:** `:modules:payment`

## Boundary

Payment owns payment attempts, saved methods, refund operations, the transaction
ledger, merchant balances, payouts, settlement entries and COD reconciliation.
It talks to Stripe and VNPay through provider adapters. Ordering owns order
state; Payment publishes the payment outcome and Ordering reacts to it.

```mermaid
flowchart TB
    Clients[Buyer / merchant / admin APIs] --> REST[Payment REST adapters]
    REST --> App[Payment application services]

    subgraph Storage[Module-owned storage]
        DB[(Payment PostgreSQL)]
    end

    subgraph External[External dependencies]
        Stripe[Stripe]
        Vnpay[VNPay]
        StripeConnect[Stripe Connect]
    end

    subgraph Shared[Shared contracts]
        Contracts[Payment initiation, order/settlement and merchant commission contracts]
    end

    App --> DB
    App --> Stripe
    App --> Vnpay
    App --> StripeConnect
    App --> Contracts
```

## Main flows

### Initiation and confirmation

`PaymentService.initiate` is idempotent by `payments.idempotency_key`. It loads
the target order(s) through `OrderQueryPort`, verifies ownership and currency,
and persists an `INITIATED` payment before contacting the gateway. Provider I/O
happens outside the database transaction.

```mermaid
sequenceDiagram
    participant Client as Ordering or buyer API
    participant Pay as PaymentService
    participant DB as Payment database
    participant Provider as Stripe or VNPay
    participant Events as Integration events

    Client->>Pay: initiate order and idempotency key
    Pay->>DB: check idempotency, paid order and saved method
    Pay->>DB: save INITIATED payment and outbox record
    Pay->>Provider: authorize or create payment intent
    alt captured immediately
        Pay->>DB: lock payment, mark PAID and write CREDIT ledger
        Pay->>Events: PaymentCapturedIntegrationEvent
        Pay-->>Client: paid payment
    else redirect or 3DS required
        Pay-->>Client: payment with auth URL or client secret
        Client->>Pay: sync after gateway completion
        Pay->>Provider: fetch provider status
        Pay->>DB: mark PAID or FAILED with amount/currency checks
        Pay->>Events: PaymentCaptured or PaymentFailed
    else declined
        Pay->>DB: mark FAILED
        Pay->>Events: PaymentFailedIntegrationEvent
    end
```

A captured or failed transition re-reads the payment under a row lock. A
captured amount and currency must match the stored values. Only the first caller
writes the ledger entry and publishes `PaymentCaptured`; concurrent webhooks
observe `PAID` and do nothing.

Cancellation first reconciles with the provider. If the provider cannot stop the
intent, the payment remains non-terminal for a later webhook or sync instead of
being marked failed locally. During order cancellation, Ordering calls
`PaymentInitiatePort.cancelPendingForOrder`, which delegates to
`PaymentService.cancelPendingForOrder` to reconcile and cancel pending attempts
for that order; a provider failure becomes an Ordering compensation task.

When `payment.timeout.enabled=true`, `PaymentTimeoutScheduler` looks for stale
`INITIATED`/`PROCESSING` payments on timeout-capable gateways and payments
without a provider transaction. Stripe is reconciled and its intent is
cancelled before failing. VNPay has no cancel API, so its payment is failed
locally after the configured VNPay expiry plus a five-minute safety grace;
payments without a transaction are failed directly. Other pending attempts
remain for webhook/sync handling. A late VNPay success after the local timeout
is treated as a late capture and routed through the refund path.

### Webhooks and provider security

Stripe webhooks enter through `/api/v1/payments/webhooks/stripe` and are
verified by the gateway adapter using Stripe's `Stripe-Signature` header (the
controller also accepts a legacy `X-Signature` fallback). Configure the Stripe
webhook endpoint to `POST /api/v1/payments/webhooks/stripe` and keep
`STRIPE_WEBHOOK_SECRET` equal to the endpoint's signing secret; Stripe signs
with `Stripe-Signature`, and events confirm/fail payments and therefore drive
order approval/cancellation asynchronously. VNPay has separate return and IPN
endpoints: `/api/v1/payments/vnpay/return` and `/api/v1/payments/vnpay/ipn`.
VNPay verifies the HMAC-SHA512 signature before confirming or failing the
payment; `/ipn` accepts VNPay's server-to-server GET callback as well as POST.
`VNPAY_RETURN_URL` must point to the backend `/api/v1/payments/vnpay/return`
endpoint (browser redirect), `VNPAY_FRONTEND_RETURN_URL` to the storefront
`/payments/return` page, and the VNPay merchant portal IPN URL to the public
`/api/v1/payments/vnpay/ipn` endpoint. Returning from VNPay with a cancel or
error response code fails the payment and cancels the pending order.

Stripe Connect account updates use a separate webhook and update merchant
charges/payouts capability through `MerchantQueryPort`.

### Refunds

Refunds require an idempotency key. Payment stores a `PENDING` refund operation
before the provider call, validates the remaining refundable amount and
currency, and only then calls the provider. An accepted refund marks the
operation succeeded, updates the payment's refunded amount, writes a `DEBIT`
ledger entry and publishes `PaymentRefunded`.

If the provider rejects the refund, the operation is marked `FAILED` and the
caller receives a gateway error. Ordering's compensation/refund retry scheduler
can retry with the same idempotency key. A previous failed operation is allowed
to become pending again so a transient provider outage does not block future
attempts.

### Settlement, payouts and COD

Settlement listens to order and payment events:

- `OrderApproved` records a `SALE` settlement entry and adds the net amount to
  the merchant's pending balance.
- `OrderCompleted` moves the remaining net amount from pending to available for
  prepaid orders. COD orders stay pending until remittance is reconciled.
- `PaymentRefunded` allocates the refund across pending, available and
  receivable balances, preserving the merchant's commission proportion.
- `ShipmentRegistered` creates a COD reconciliation row for COD orders.
- A COD reconciliation marked `REMITTED` releases that order's pending amount
  into available.

Payouts debit available balance and write a `PAYOUT_DEBIT` ledger entry.
Completion or failure/cancellation is an explicit admin/merchant lifecycle.
Auto-payout is disabled by default and only runs when
`payment.auto-payout.enabled=true`.

## API surface

Routes are grouped under:

| Route group | Purpose |
|---|---|
| `/api/v1/payments` | Initiate, sync, cancel, refund and read payments; admin listing and by-order lookup. |
| `/api/v1/payments/methods` | Saved payment methods and Stripe SetupIntent flows. |
| `/api/v1/payments/webhooks/{gateway}` | Stripe/VNPay gateway callbacks. |
| `/api/v1/payments/vnpay/return`, `/api/v1/payments/vnpay/ipn` | VNPay browser return and IPN callback. |
| `/api/v1/payments/stripe-connect` | Merchant Stripe Connect onboarding link. |
| `/api/v1/payments/webhooks/stripe-connect` | Stripe Connect account updates. |
| `/api/v1/payments/merchant` | Merchant balances, payout requests and payout history. |
| `/api/v1/admin/payouts` | Admin payout decisions and analytics. |
| `/api/v1/payments/admin/analytics` | Payment analytics. |
| `/api/v1/payments/admin/cod-reconciliations` | COD reconciliation list, statistics and reconciliation actions. |

Buyer routes require authentication and ownership. Admin payment/refund routes
require `SYSTEM_ADMIN` or `CS_ADMIN`; merchant payout routes require merchant
ownership.

## Data model

`V5.0__init_payment_schema.sql` creates the payment tables. It declares no
cross-table or cross-module foreign keys; relationships below are logical and
enforced by application code and unique indexes.

```mermaid
erDiagram
    payments ||--o{ payment_refund_operations : has
    payments ||--o{ transaction_ledgers : posts
    merchant_payouts ||--o{ settlement_ledger : records

    payment_methods {
        varchar method_id PK
        varchar user_id
        varchar provider
        varchar gateway_token
        varchar status
    }
    payments {
        varchar payment_id PK
        varchar order_id
        varchar user_id
        varchar payment_method_id
        numeric amount
        numeric refunded_amount
        varchar currency
        varchar gateway
        varchar idempotency_key UK
        varchar status
    }
    payment_refund_operations {
        varchar idempotency_key PK
        varchar payment_id
        numeric amount
        varchar currency
        varchar status
    }
    transaction_ledgers {
        varchar ledger_id PK
        varchar payment_id
        numeric amount
        varchar currency
        varchar type
        varchar gateway_transaction_no
    }
    payment_preferences {
        varchar user_id PK
        varchar payment_type
        varchar payment_method_id
    }
    merchant_balances {
        varchar merchant_id PK
        varchar currency PK
        numeric pending
        numeric available
        numeric receivable
    }
    merchant_payouts {
        varchar payout_id PK
        varchar merchant_id
        numeric amount
        varchar currency
        varchar status
    }
    settlement_ledger {
        varchar entry_id PK
        varchar merchant_id
        varchar order_id
        varchar payment_id
        varchar payout_id
        varchar kind
        numeric gross
        numeric commission
        numeric net
    }
    cod_reconciliations {
        varchar cod_id PK
        varchar order_id UK
        varchar shipment_id
        varchar merchant_id
        numeric expected_amount
        numeric collected_amount
        varchar status
    }
```

| Table | What it stores and key relationships |
|---|---|
| `payment_methods` | Saved gateway token, provider, last four digits and verification state for a user. `method_id` is the PK; `user_id` has no Identity FK. |
| `payments` | Payment attempt for an order or payment group, amount/currency, gateway, idempotency key, transaction reference and status. `payment_id` is the PK; `idempotency_key` is unique; `refunded_amount <= amount` is enforced. |
| `payment_refund_operations` | Refund idempotency record with amount, currency, provider refund reference and `PENDING/SUCCEEDED/FAILED` state. `idempotency_key` is the PK. |
| `transaction_ledgers` | Append-only CREDIT/DEBIT ledger per payment and gateway transaction. `ledger_id` is the PK; indexes support reconciliation by gateway and transaction number. |
| `payment_preferences` | One row per user for the preferred payment type and saved method. `user_id` is the PK. |
| `merchant_balances` | Pending, available and receivable balances per `(merchant_id, currency)`; all amounts are constrained non-negative. |
| `merchant_payouts` | Merchant payout request and lifecycle, bank details, external reference and failure reason. `payout_id` is the PK; amount must be positive. |
| `settlement_ledger` | Financial settlement history for sales, available moves, refunds, payouts and reversals. `entry_id` is the PK; `kind` is constrained to the supported settlement operation types. |
| `cod_reconciliations` | COD collection and carrier remittance state per order. `cod_id` is the PK; `order_id` is unique; status is `PENDING`, `REMITTED` or `MISMATCH`. |

## Ports and events

### Inbound ports and events

| Caller | Inbound port | Inbound event | Purpose |
|---|---|---|---|
| Ordering | `PaymentInitiatePort` | — | Initiate a gateway payment, refund a paid order, or cancel pending payment attempts through the payment module. |
| Ordering | — | `OrderApprovedIntegrationEvent` | Record the sale and add the merchant net amount to pending. |
| Ordering | — | `OrderCompletedIntegrationEvent` | Move prepaid order funds from pending to available. |
| Shipping | — | `ShipmentRegisteredIntegrationEvent` | Create a COD reconciliation record when the order is COD. |
| Payment itself | — | `PaymentRefundedIntegrationEvent` | Allocate the refund against merchant balances. |

### Outbound ports and events

| Destination | Outbound port / publisher | Outbound event | Purpose |
|---|---|---|---|
| Ordering | `OrderQueryPort` | — | Load order totals, ownership, status and refund eligibility. |
| Catalog | `MerchantQueryPort` | — | Resolve merchant ownership and Stripe Connect state; persist Stripe account updates. |
| Catalog | `PlatformCommissionQueryPort` | — | Read the platform commission rate for settlement and Stripe application fees. |
| Stripe | `StripeSetupIntentPort` | — | Create/complete SetupIntents for saved cards. |
| Stripe | `StripeConnectPort` | — | Create Express accounts, onboarding links and read account capabilities. |
| Stripe | `StripeConnectWebhookPort` | — | Verify and parse Stripe Connect account events. |
| Stripe / VNPay | `PaymentProviderRouter` → `PaymentProviderClient` | — | Authorize, cancel, query, refund and verify gateway callbacks. |
| Local invoice storage | `InvoiceStorage` | — | Store a generated invoice URL; failure does not block capture. |
| Ordering | `PaymentIntegrationEventPublisherPort` | `PaymentCapturedIntegrationEvent` | The order may be approved after capture. |
| Ordering | `PaymentIntegrationEventPublisherPort` | `PaymentFailedIntegrationEvent` | The order is cancelled after failure. |
| Settlement | `PaymentIntegrationEventPublisherPort` | `PaymentRefundedIntegrationEvent` | Merchant balance and settlement refund allocation. |

`PaymentPaidIntegrationEvent` currently has a listener in Recommendation, but
Payment publishes `PaymentCapturedIntegrationEvent` and has no active publisher
for `PaymentPaid`; purchase interaction ingestion therefore has no producer in
this codebase.

## Configuration and background work

`modules/payment/src/main/resources/application-payment.yml` defines:

| YAML group | What it configures |
|---|---|
| `payment.provider.stripe` | Enablement, API key and webhook secret. |
| `payment.provider.vnpay` | Enablement, terminal code, hash secret, URLs, API version/command, currency, locale and expiry. |
| `payment.auto-payout` | Enable flag, threshold, reserve percent/amount, currency, batch size and cron. Disabled by default. |
| `payment.timeout` | Enable flag (default true), pending-payment timeout (15 min), polling delay (60 s) and batch size (100). VNPay uses its configured expiry plus a five-minute grace. |
| `payment.invoice` | Base URL used for generated invoice links. |
| `payment.defaults`, `payment.analytics` | Default currency and analytics time zone/range limits. |

| Worker | Schedule / condition | Purpose |
|---|---|---|
| `AutoPayoutScheduler` | Cron `0 0 2 * * *`; only when `payment.auto-payout.enabled=true` | Creates payout requests for eligible merchant balances. |
| `PaymentTimeoutScheduler` | `payment.timeout.delay-ms` (default 60 s); only when `payment.timeout.enabled=true` | Expires stale pending attempts on timeout-capable gateways or without a provider transaction, marking them `PAYMENT_TIMEOUT`; metrics expose `payment.timeout.outcome`. |
| `SettlementReconciliationScheduler` | Daily at 04:11 server time | Compares merchant balances with settlement-ledger deltas and reports mismatches. |

`ResilientPaymentProviderClient` wraps provider operations with retry and a
per-gateway/per-operation circuit breaker. Refund calls are deliberately not
retried at the provider wrapper; the caller's persisted retry task owns retrying
a failed refund.

## Tests

Tests live under `modules/payment/src/test`. Coverage is concentrated in these
areas:

| Area | Representative tests | What is covered |
|---|---|---|
| Payment initiation and lifecycle | `PaymentServiceTest`, `PaymentTest`, `PaymentStatusTest`, `PaymentPersistenceAdapterTest`, `PaymentControllerWebTest`, `PaymentIntegrationAdaptersTest`, `PaymentTimeoutSchedulerTest`, `PaymentTimeoutWorkerTest` | Idempotency replay including concurrent insert race, ownership/order totals/group currency, saved-method verification, async redirect/auth URL, sync and cancel races, paid/failed transition locking, ledger written once, order-cancellation payment cleanup, pending-payment timeout/cancel behavior, invoice attachment failure tolerance, and exception mapping. |
| Gateways and webhooks | `PaymentWebhookServiceTest`, `PaymentWebhookControllerWebTest`, `VnpayWebhookServiceTest`, `VnpayReturnControllerWebTest`, `VnpayPaymentProviderClientTest`, `StripePaymentProviderClientTest`, `PaymentProviderRoutersTest`, `DefaultPaymentProviderRouterTest` | Gateway selection, signature/parsing validation, ignorable Stripe events, VNPay return/IPN result codes, redirect encoding, provider request/response mapping and error handling. |
| Stripe Connect | `StripeConnectAdapterTest`, `StripeConnectServiceTest`, `StripeConnectWebhookAdapterTest`, `StripeConnectWebhookServiceTest`, `StripeConnectControllerWebTest`, `StripeConnectWebhookControllerWebTest` | Express account/onboarding link creation, account capability sync, webhook verification/event filtering, merchant metadata mapping and controller authorization. |
| Refunds and settlement | `PaymentServiceTest`, `SettlementServiceTest`, `ReconciliationServiceTest`, `SettlementBalanceReconciliationServiceTest`, `MerchantBalanceTest`, `TransactionLedgerTest`, `SettlementPersistenceAdaptersTest`, `TransactionLedgerPersistenceAdapterTest` | Refund idempotency/payload conflict/remaining-amount caps/provider decline, DEBIT ledger creation, commission rounding, pending-to-available moves, receivable handling, partial-refund allocation, COD payout release, duplicate-effect protection and balance reconciliation. |
| Payout and COD reconciliation | `PayoutServiceTest`, `MerchantPayoutTest`, `MerchantPayoutControllerWebTest`, `AdminPayoutControllerWebTest`, `CodReconciliationServiceTest`, `CodReconciliationTest`, `AutoPayoutSchedulerTest`, `AutoPayoutWorkerTest`, `AutoPayoutSafetyValidatorTest` | Payout balance debit/reversal, ownership checks, complete/fail/cancel transitions, COD register/reconcile/remittance behavior, auto-payout eligibility, safety validation and scheduler isolation. |
| Saved methods and preferences | `PaymentMethodServiceTest`, `PaymentMethodTest`, `PaymentMethodStatusTest`, `PaymentMethodPersistenceAdapterTest`, `PaymentMethodControllerWebTest`, `PaymentPreferenceServiceTest`, `PaymentPreferencePersistenceAdapterTest`, `StripeSetupIntentAdapterTest` | Method ownership, LINKED/VERIFIED transitions, SetupIntent create/complete, preference update, method removal and persistence mappings. |
| Configuration and REST surface | `PaymentPropertiesConfigTest`, `VnpayPropertiesTest`, `PaymentIntegrationEventPublisherTest`, `PaymentControllerWebTest`, `PaymentMethodControllerWebTest`, `MerchantPayoutControllerWebTest`, `AdminPayoutControllerWebTest`, `AdminPaymentAnalyticsControllerWebTest` | Configuration binding/validation, integration event payloads, request validation, role/ownership checks, response envelopes and error mapping. |
