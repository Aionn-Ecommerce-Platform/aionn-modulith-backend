# 04. Ordering

**Gradle module:** `:modules:ordering`

## Boundary

Ordering owns buyer carts, order/group-order records, order state transitions,
return requests and retryable compensation tasks. It coordinates Catalog,
Inventory, Promotion, Payment and Shipping through contracts; their records stay
owned by those modules.

```mermaid
flowchart TB
    Clients[Buyer / merchant / admin / UCP APIs] --> REST[Ordering REST adapters]
    REST --> App[Ordering application services]

    subgraph Storage[Module-owned storage]
        DB[(Ordering PostgreSQL)]
    end

    subgraph External[External dependencies]
        Catalog[Catalog module]
        Inventory[Inventory module]
        Promotion[Promotion module]
        Payment[Payment module]
        Shipping[Shipping module]
    end

    subgraph Shared[Shared contracts]
        Contracts[Cart, checkout, order, return and order lifecycle contracts]
    end

    App --> DB
    App --> Catalog
    App --> Inventory
    App --> Promotion
    App --> Payment
    App --> Shipping
    App --> Contracts
```

## Main flows

### Cart and checkout

`OrderService` supports cart checkout, headless placement and multi-merchant
group checkout. A group has one child order per merchant under a shared group
ID. The placement idempotency record is keyed by `(user_id, idempotency_key)`.

```mermaid
sequenceDiagram
    actor Buyer
    participant API as Ordering API / OrderPlacementPort
    participant Order as OrderService
    participant Catalog as Catalog pricing port
    participant Shipping as Shipping quote port
    participant Promotion as Voucher / flash-sale ports
    participant Inventory as Inventory reservation port
    participant DB as Ordering database + outbox

    Buyer->>API: place order
    API->>Order: PlaceOrderCommand
    Order->>DB: claim idempotency key
    Order->>Catalog: resolve SKU price, merchant and parcel data
    Order->>Shipping: quote delivery
    Order->>Promotion: reserve flash-sale allocation
    Order->>Inventory: reserveAll(orderId, lines, TTL)
    Order->>Promotion: apply selected vouchers
    Order->>DB: save order(s), items, placement result and events
    Order->>DB: complete idempotency operation
    Order-->>API: order result
    API-->>Buyer: order details
```

Placement validates active SKUs and currency, reserves flash-sale and inventory
capacity, then saves orders and consumes vouchers in the placement transaction.
After a successful cart checkout, purchased lines are removed from a fresh cart
snapshot; cancelled/rejected idempotent replays do not remove re-added lines.
Prepaid orders remain `PENDING` for payment; COD orders are approved during
placement. `OrderPlacedIntegrationEvent` is published through the outbox.

### Fulfillment and cancellation

The order lifecycle is `PENDING -> APPROVED -> PREPARING -> SHIPPED ->
COMPLETED`; payment failure, cancellation, merchant rejection or carrier return
can end an order earlier. Merchant preparation registers shipment through
Shipping and keeps a persisted retry task if registration fails. Payment and
shipping integration events advance the order after checkout.

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> APPROVED: payment captured or COD
    PENDING --> CANCELLED: buyer / admin / payment failure / timeout
    PENDING --> REJECTED: merchant rejects
    APPROVED --> PREPARING: merchant confirms preparation
    APPROVED --> CANCELLED: cancellation
    APPROVED --> REJECTED: merchant rejects
    PREPARING --> SHIPPED: carrier dispatch
    PREPARING --> CANCELLED: cancellation / carrier return
    SHIPPED --> COMPLETED: carrier delivery
    SHIPPED --> CANCELLED: carrier return
    COMPLETED --> [*]
    CANCELLED --> [*]
    REJECTED --> [*]
```

Carrier return changes an eligible `PREPARING`/`SHIPPED` order to `CANCELLED`
with reason `RETURNED_TO_SENDER`. Prepaid refunds are limited to goods value
(`totalAmount - shippingFee`); COD orders have no gateway refund. The refund
compensation task is persisted with the cancellation so a restart cannot lose
the refund intent.

Cancellation is orchestrated by `OrderCancellationOrchestrator`. In the same
transaction as the order cancellation it inserts durable command tasks for stock
reservation, flash-sale and voucher release, pending payment cancellation and
open-shipment cancellation; after commit it executes those tasks immediately.
A task that fails or is interrupted remains `PENDING` in
`ordering_compensation_tasks` and is retried by `CompensationRetryScheduler`.
Refund intent for a cancelled prepaid order is also persisted in the
cancellation transaction. Payment and Shipping outcome events remain triggers
into Ordering's lifecycle handlers, while Ordering owns the order state
transition and downstream compensation.

Tasks that exhaust `ordering.compensation.max-attempts` (default 10 failed
retry attempts) move to `DEAD_LETTER`. Operators with `ROLE_SYSTEM_ADMIN` can
list them with `GET /api/v1/admin/ordering/compensation/dead-letters` (bounded
`page`/`size` pagination) and requeue one with
`POST /api/v1/admin/ordering/compensation/dead-letters/{taskId}/requeue`.
Requeue resets `attempts` and `last_error`, schedules the task for the next
retry sweep (`PENDING`, or `AMOUNT_PENDING` for refund tasks with an amount),
and leaves the task idempotent for the retry service.

### Returns and refunds

- Return requests are allowed within the configured window (default: 7 days
  after order completion), require at least one valid order item and evidence,
  and cannot exceed the remaining returnable quantity.
- The merchant approves/rejects the request and selects a receiving warehouse.
- Approval inserts a durable `RETURN_PICKUP_CREATE` task through
  `OrderReturnOrchestrator` and calls `ShippingGateway.createReturnPickup` after
  commit; failures are retried by `CompensationRetryScheduler`. The merchant or
  admin confirms receipt in Ordering; receipt is not inferred from the pickup
  shipment event.
- On `ITEM_RECEIVED`, Ordering attempts restock and then attempts the refund.
  A stock failure is logged for manual reconciliation and does not block the
  refund attempt. Refunds are capped at paid goods value and exclude shipping.
- Refund failures remain retryable and are exposed for merchant/admin follow-up.

```mermaid
stateDiagram-v2
    [*] --> REQUESTED
    REQUESTED --> APPROVED: merchant approves
    REQUESTED --> REJECTED: merchant rejects
    REQUESTED --> CANCELLED: buyer cancels
    APPROVED --> ITEM_RECEIVED: merchant/admin confirms receipt
    APPROVED --> REJECTED: return cannot be accepted
    ITEM_RECEIVED --> [*]: restock attempt + refund workflow
    REJECTED --> [*]
    CANCELLED --> [*]
```

## API surface

The public API is under `/api/v1/ordering`:

- `/cart`: retrieve/update lines, clear cart and apply/remove vouchers;
- `/orders`: place/group orders, buyer and merchant order views, fulfillment
  actions, cancellation, shipping details and analytics;
- `/returns`: buyer requests/cancellation, merchant approval/receipt, status and
  summaries.

Admin return operations use `/api/v1/admin/ordering/returns` for review,
analytics and refund retry.

Authorization and ownership checks are enforced at both controller and service
boundaries.

## Data model

The ER diagram uses the table names and foreign keys from `V4.0`. Cross-module
user, merchant, SKU, payment, warehouse and reservation IDs are stored as
values; they do not create foreign keys into other modules.

```mermaid
erDiagram
    carts ||--o{ cart_items : contains
    orders ||--o{ order_items : contains
    orders ||--o{ order_returns : has
    order_returns ||--o{ order_return_items : contains

    carts {
        varchar cart_id PK
        varchar user_id UK
        varchar voucher_code
    }
    cart_items {
        varchar cart_id PK, FK
        varchar sku_id PK
        int qty
    }
    orders {
        varchar order_id PK
        varchar parent_order_id
        varchar user_id
        varchar merchant_id
        varchar payment_id
        varchar status
        varchar order_sn UK
    }
    order_items {
        varchar order_id PK, FK
        varchar sku_id PK
        int qty
        varchar warehouse_id
        varchar reservation_id
    }
    order_returns {
        varchar return_id PK
        varchar order_id FK
        varchar user_id
        varchar merchant_id
        varchar return_warehouse_id
        varchar status
        varchar refund_status
    }
    order_return_items {
        varchar return_id PK, FK
        varchar sku_id PK
        int qty
        numeric refund_amount
    }
    ordering_compensation_tasks {
        varchar task_id PK
        varchar task_type
        varchar order_id
        numeric amount
        varchar currency
        varchar status
    }
    order_placement_operations {
        varchar user_id PK
        varchar idempotency_key PK
        varchar order_id UK
        varchar request_hash
        varchar status
    }
```

| Table | What it stores and key relationships |
|---|---|
| `carts` | One cart per user, with the selected voucher. `cart_id` is the PK; `user_id` is unique and has no Identity FK. |
| `cart_items` | SKU and quantity in a cart. Composite PK `(cart_id, sku_id)`; `cart_id` references `carts`; `sku_id` has no Catalog FK. |
| `orders` | Buyer/merchant order state, amount/currency, payment and shipping references, address snapshot, completion/cancellation times and optional parent/group ID. `order_id` is the PK; `order_sn` is unique. The parent and cross-module IDs have no FKs. |
| `order_items` | Purchased SKU, quantity, unit-price/name/image snapshots, warehouse and reservation IDs. Composite PK `(order_id, sku_id)`; `order_id` references `orders`; quantity must be positive. |
| `order_returns` | Return reason/evidence, selected warehouse, status and refund retry state. `return_id` is the PK; `order_id` references `orders`. A partial unique index allows one active return per order. |
| `order_return_items` | Returned SKU quantities and calculated item refund amounts. Composite PK `(return_id, sku_id)`; `return_id` references `order_returns`; quantity must be positive. |
| `ordering_compensation_tasks` | Durable retry intent for reservation/voucher/flash-sale release, payment cancellation, shipment cancellation, return pickup creation, stock commit, shipment registration and refunds. `task_id` is the PK; related user/order/resource IDs have no FKs. `V4.1` adds refund `amount` and `currency`. |
| `order_placement_operations` | Idempotent placement claim/result keyed by `(user_id, idempotency_key)`; `order_id` is unique. IDs are stored without FKs. |

## Ports and events

The tables list active cross-module connections in this repository.

### Inbound ports and events

| Caller | Inbound port | Inbound event | Purpose |
|---|---|---|---|
| Catalog, UCP Commerce API | `CartOperationsPort` | — | Read or mutate a buyer cart. |
| UCP Commerce API | `CheckoutQuotePort` | — | Quote order line, discount and shipping totals. |
| UCP Commerce API | `OrderPlacementPort` | — | Place a headless checkout through Ordering. |
| Catalog, UCP Commerce API | `OrderSnapshotQueryPort` | — | Read an order snapshot without exposing Ordering entities. |
| Catalog, Identity, Inventory, Notification, Payment, Recommendation, Shipping | `OrderQueryPort` | — | Read order summary, status, review eligibility or delivered lines. |
| Shipping | `ReturnLookupPort` | - | Read approved return details while fulfilling a reverse pickup. |
| Payment | — | `PaymentCapturedIntegrationEvent` | Approve the paid order. |
| Payment | — | `PaymentFailedIntegrationEvent` | Cancel the failed order and release related allocations. |
| Inventory | — | `StockCommittedIntegrationEvent` | Record the stock-commit audit event. |
| Inventory | — | `StockReservationFailedIntegrationEvent` | Record the failed-reservation audit event. |
| Shipping | — | `ShipmentDispatchedIntegrationEvent` | Move the order to `SHIPPED` and commit stock reservations. |
| Shipping | — | `ShipmentDeliveredIntegrationEvent` | Complete the order after all outbound shipments are delivered. |
| Shipping | — | `ShipmentDeliveryFailedIntegrationEvent` | After three delivery attempts, handle as a carrier return. |
| Shipping | — | `ShipmentReturnedIntegrationEvent` | Cancel and refund eligible prepaid orders. |
| Shipping | — | `ShipmentCancelledIntegrationEvent` | Record the carrier cancellation. |

### Outbound ports and events

| Destination | Outbound port / publisher | Outbound event | Purpose |
|---|---|---|---|
| Catalog | `MerchantQueryPort` | — | Resolve merchant owner and merchant details. |
| Catalog | `MerchantOwnershipVerifierPort` | — | Validate merchant ownership for merchant-order operations. |
| Catalog | `PricingQueryPort` | — | Resolve active SKU prices, merchant, category and parcel details. |
| Inventory | `InventoryStockReservationPort` | — | Reserve, commit and release order stock. |
| Inventory | `WarehouseSelectorPort` | — | Select an active warehouse with stock for the SKU. |
| Inventory | `InventoryRestockPort` | — | Restock returned goods after receipt is confirmed. |
| Promotion | `VoucherApplyPort` | — | Validate/apply and release voucher allocations. |
| Promotion | `FlashSaleQueryPort` | — | Reserve/release flash-sale capacity. |
| Payment | `PaymentInitiatePort` | - | Refund a paid order and cancel pending payment attempts; retry intents are persisted as compensation tasks. |
| Shipping | `ShippingFulfillmentPort` | - | Quote shipping, create/register shipments, query shipment state, cancel open shipments and create return pickups. |
| Shipping | `ShipmentItemQueryPort` | — | Check delivered SKU quantities for review eligibility. |
| Recommendation | `CartIntegrationEventPublisherPort` | `CartItemAddedIntegrationEvent` | Publish cart activity. |
| Recommendation, UCP Commerce API | `OrderingIntegrationEventPublisherPort` | `OrderPlacedIntegrationEvent` | Announce new order placement. |
| Payment, UCP Commerce API | `OrderingIntegrationEventPublisherPort` | `OrderApprovedIntegrationEvent` | Announce payment approval. |
| UCP Commerce API | `OrderingIntegrationEventPublisherPort` | `OrderShippedIntegrationEvent` | Announce shipment/order dispatch. |
| Catalog, Payment, UCP Commerce API | `OrderingIntegrationEventPublisherPort` | `OrderCompletedIntegrationEvent` | Announce completed delivery. |
| UCP Commerce API | `OrderingIntegrationEventPublisherPort` | `OrderCancelledIntegrationEvent` | Forward cancellation and its reason to UCP as a side effect. |

### Background work

| Worker | Schedule / condition | Purpose |
|---|---|---|
| `OrderAutoCancelScheduler` | `ordering.auto-cancel.delay-ms` (default 60 s); enabled by default | Cancels `PENDING` orders older than `ordering.auto-cancel.timeout-minutes` (default 15), rechecking under a row lock and then running cancellation orchestration. |
| `CompensationRetryScheduler` | `ordering.compensation.delay-ms` (default 30 s) | Retries persisted tasks using `ordering.compensation.max-attempts` and `batch-size`. |
| `ReturnRefundRetryScheduler` | `ordering.return-refund.delay-ms` (default 30 s) | Retries eligible return refunds using `ordering.return.refund-max-attempts` and `refund-batch-size`. |
| `ShipmentRegistrationReconciliationScheduler` | `ordering.shipment-reconcile.delay-ms` (default 60 s); enabled when unset | Rechecks `PREPARING` orders stale for 5 minutes, up to 100 per sweep, and re-enqueues missing shipment registration. |

Order writes and their events use the shared transactional outbox. Placement
claims are idempotent; retryable cross-module work is stored in
`ordering_compensation_tasks`. Cancellation commands to Payment, Promotion and
Shipping are issued by `OrderCancellationOrchestrator`; `OrderCancelledIntegrationEvent`
remains for side-effect consumers such as UCP. Late captures on cancelled orders
produce refund compensation tasks.

## Configuration and tests

`modules/ordering/src/main/resources/application-ordering.yml` defines
environment-overridable defaults:

| YAML group | What it configures |
|---|---|
| `ordering.return` | Return window (7 days), refund retry attempts (5) and batch size (100). |
| `ordering.reservation` | Stock reservation TTL passed to Inventory (86,400 seconds by default). |
| `ordering.auto-cancel` | Enable flag, pending-order timeout (15 min), polling delay (60 s) and batch size (100). |
| `ordering.compensation` | Retry attempt limit (10) and batch size (100). |
| `ordering.analytics` | Time zone and default date ranges/top-result limits. |
| `ordering.defaults` | Default order currency (`VND`). |

Tests live under `modules/ordering/src/test`. Coverage is concentrated in these
areas:

| Area | Representative tests | What is covered |
|---|---|---|
| Cart and placement | `CartServiceTest`, `CartTest`, `CartPersistenceAdapterTest`, `OrderServiceTest`, `OrderingCartAdapterTest`, `ResilientCatalogPricingAdapterTest`, `ResilientStockReservationAdapterTest`, `VoucherApplyAdapterTest`, `ShippingFulfillmentAdapterTest` | Cart mutations/vouchers, cart ownership, idempotency and replay, group totals/currency, quote-before-reserve, stock/flash-sale/voucher compensation, cart clearing after placement, saved-address/checkout adapter mapping and carrier/stock failure translation. |
| Order lifecycle | `OrderServiceTest`, `OrderCancellationOrchestratorTest`, `OrderTest`, `OrderingIntegrationListenersTest`, `OrderingIntegrationListenersBranchTest`, `OrderAutoCancelWorkerTest`, `OrderAutoCancelSchedulerTest`, `OrderIntegrationEventPublisherTest`, `OrderingIntegrationEventPublisherTest` | Payment captured/failed handling, payment-timeout reason mapping, shipment dispatch/delivery/return/cancel handling, all-shipments-delivered completion, carrier-return goods-only refund, COD cancellation without refund, stock commit on ship, cancellation participant commands and compensation tasks, auto-cancel races and order event payloads. |
| Returns and refund workflow | `OrderReturnServiceTest`, `OrderReturnOrchestratorTest`, `OrderReturnTest`, `OrderReturnPersistenceAdapterTest`, `OrderReturnControllerWebTest`, `AdminOrderReturnControllerWebTest` | Return window/evidence/reason rules, quantity caps, duplicate/foreign item rejection, approval/rejection, orchestrated reverse pickup task, receipt-before-refund, restock invocation, refund retry after receipt, idempotent approval and controller validation/error mapping. |
| Compensation and recovery | `CompensationRetryServiceTest`, `CompensationRetrySchedulerTest`, `JdbcCompensationTaskAdapterTest`, `CompensationDeadLetterMetricsTest`, `SpringCompensationRetryPolicyTest` | Every task type (reservation/voucher/flash-sale release, payment/shipment cancellation, return pickup creation, stock commit, shipment registration, refund), exponential backoff, dead-letter on final attempt, failure persistence and metrics. |
| Persistence, adapters and policies | `OrderPersistenceAdapterTest`, `JdbcOrderPlacementOperationAdapterTest`, `OrderingOrderQueryAdapterTest`, `OrderingOrderSnapshotAdapterTest`, `OrderingOrderPlacementAdapterTest`, `OrderingCheckoutQuoteAdapterTest`, `OrderSnGeneratorTest`, policy tests | Entity/domain mapping, placement-operation persistence, query/snapshot/return-lookup mapping, UCP/headless placement, shipping quote calculation, order-number generation and configured limits/windows. |
| REST controllers | `CartControllerWebTest`, `OrderControllerWebTest`, `OrderReturnControllerWebTest`, `AdminOrderReturnControllerWebTest` | Authentication/validation, response envelopes, order/return authorization and not-found/forbidden mapping across buyer, merchant and admin endpoints. |
