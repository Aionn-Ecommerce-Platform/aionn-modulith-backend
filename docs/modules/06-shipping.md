# 06. Shipping

**Gradle module:** `:modules:shipping`

## Boundary

Shipping owns address resolution, quotes, outbound/return shipment records,
carrier registration/labels, tracking events, webhook deduplication and carrier
status application. GHN is the carrier adapter. Ordering owns order state and
fulfillment policy; shipping publishes shipment events and Ordering applies the
ones that change the order.

```mermaid
flowchart TB
    Clients[Buyer / merchant / admin APIs and carrier webhook] --> REST[Shipping REST adapters]
    REST --> App[Shipping application services]

    subgraph Storage[Module-owned storage]
        DB[(Shipping PostgreSQL)]
    end

    subgraph Ports[Provider ports]
        GHN[GHN carrier adapter]
    end

    subgraph Shared[Shared contracts]
        Contracts[Shipping contracts and integration events<br/>fulfillment, shipment items, address validation, shipment events]
    end

    App --> DB
    App --> GHN
    App --> Contracts
```

## Main flows

### Address validation and quotes

`GhnAddressResolver` maps Identity/Inventory geography codes or names to GHN's
current province/district/ward catalogue. It resolves both destination and
pickup addresses. `GhnWarehouseAddressValidationAdapter` exposes the same check
to Inventory through `WarehouseAddressValidationPort`; invalid address codes
return a validation message, while a carrier outage throws so the caller retries
instead of treating valid codes as invalid.

`ShipmentService.quote` groups parcels by warehouse, resolves parcel dimensions
from catalog when the request carries SKU quantities, consolidates parcels into
consignments and requests carrier fee/lead-time information. Warehouse pickup
coordinates come from Inventory; a configured platform origin is used only when
no warehouse origin applies.

### Shipment lifecycle

`ShipmentService` creates one shipment per consolidated consignment and persists
shipment items with SKU/quantity mappings. `ShipmentCarrierOrchestrator` handles
registration, label fetching and cancellation through `CarrierClient`. Registration
is idempotent when a tracking code already exists. If creating multiple parcels
fails during carrier registration, the adapter compensates by cancelling already
registered/created shipments.

```mermaid
stateDiagram-v2
    [*] --> REQUESTED
    REQUESTED --> REGISTERED: carrier registration
    REQUESTED --> CANCELLED: cancel before pickup
    REGISTERED --> PICKED_UP: carrier pickup
    REGISTERED --> CANCELLED: cancel before pickup
    REGISTERED --> IN_TRANSIT: carrier update
    PICKED_UP --> IN_TRANSIT: carrier update
    IN_TRANSIT --> OUT_FOR_DELIVERY: carrier update
    OUT_FOR_DELIVERY --> DELIVERED: carrier delivery
    OUT_FOR_DELIVERY --> DELIVERY_FAILED: failed attempt
    PICKED_UP --> DELIVERY_FAILED: failed attempt
    IN_TRANSIT --> DELIVERY_FAILED: failed attempt
    DELIVERY_FAILED --> DELIVERED: retry succeeds
    DELIVERY_FAILED --> RETURNED: carrier returns
    PICKED_UP --> RETURNED: carrier returns
    IN_TRANSIT --> RETURNED: carrier returns
    OUT_FOR_DELIVERY --> RETURNED: carrier returns
    DELIVERED --> [*]
    RETURNED --> [*]
    CANCELLED --> [*]
```

A shipment can be `OUTBOUND` or `RETURN`. Return pickups are created from an
approved Ordering return, reuse the outbound shipment's customer address, and
use the selected Inventory warehouse as the destination. Return-pickup status
changes are stored for the return workflow but do not emit order-state events.

The status poller, when enabled, queries active tracked shipments, maps GHN
status to `ShipmentStatus`, updates shipment/event rows and publishes the same
order-facing events as webhooks. Polling uses a separate circuit breaker from
interactive quotes/registration.

### Carrier webhooks

```mermaid
sequenceDiagram
    participant Carrier as GHN
    participant API as Shipping webhook API
    participant Service as ShipmentService
    participant DB as Shipping database
    participant Events as Integration events

    Carrier->>API: POST /api/v1/shipping/webhooks/carrier
    API->>Service: ApplyCarrierWebhook command
    Service->>Service: verify secret or HMAC signature and timestamp
    Service->>DB: claim X-Event-Id or body-derived event ID
    alt event ID already processed
        Service-->>API: return existing shipment
    else new event
        Service->>DB: load shipment and update status
        Service->>DB: append shipment event
        opt outbound shipment and status changes
            Service->>Events: shipment event for Ordering/Payment/Notification
        end
        Service-->>API: accepted
    end
```

`POST /api/v1/shipping/webhooks/carrier` reads the raw body. It accepts either
the legacy `X-Webhook-Secret` header or the production `X-Webhook-Signature` +
`X-Webhook-Timestamp` HMAC-SHA256 scheme, where the signed value is
`timestamp + "." + rawBody` and the timestamp must be within five minutes.
`X-Event-Id` is the idempotency key; when absent, the adapter derives one from
the raw body. Processed IDs are persisted in `processed_carrier_webhooks`.

Recognized callback types are `PICKED_UP`, `IN_TRANSIT`, `OUT_FOR_DELIVERY`,
`DELIVERED`, `DELIVERY_FAILED`, `RETURNED` and `RETRY`. Outbound webhook
changes publish `ShipmentDispatched`, `ShipmentDelivered`,
`ShipmentDeliveryFailed` or `ShipmentReturned`; `ShipmentRegistered` is
published at registration. The status poller applies carrier status changes and
can also publish `ShipmentCancelled`. Reverse-pickup shipments stay internal to
the return flow.

## API surface

| Route group | Purpose |
|---|---|
| `/api/v1/shipping/shipments` | Quote; create/register/label/cancel shipments; inspect shipment, events and order shipments; create/list return pickups. |
| `/api/v1/shipping/address` | Validate warehouse geography against the carrier catalogue. |
| `/api/v1/shipping/webhooks/carrier` | Public carrier callback protected by webhook authentication. |

Buyer shipment reads are scoped to their order; merchant operations enforce
merchant ownership. Webhook authentication is separate from bearer/REST
authentication.

## Data model

`V6.0__init_shipping_schema.sql` creates four tables. `shipment_events` and
`shipment_items` declare foreign keys to `shipments`; order, merchant, user,
warehouse and return IDs are cross-module values.

```mermaid
erDiagram
    shipments ||--o{ shipment_events : records
    shipments ||--o{ shipment_items : contains

    shipments {
        varchar shipment_id PK
        varchar order_id
        varchar merchant_id
        varchar user_id
        varchar tracking_code UK
        varchar carrier_order_id
        varchar status
        varchar shipment_type
        varchar return_id
        varchar warehouse_id
    }
    shipment_events {
        varchar event_id PK
        varchar shipment_id FK
        varchar status
        text description
        text location
        timestamptz occurred_at
    }
    shipment_items {
        varchar shipment_id PK, FK
        varchar sku_id PK
        varchar order_id
        int qty
    }
    processed_carrier_webhooks {
        varchar event_id PK
        timestamptz processed_at
    }
```

| Table | What it stores and key relationships |
|---|---|
| `shipments` | Carrier registration and shipment state for outbound or return shipments: order/merchant/user IDs, tracking/carrier IDs, dimensions, addresses, COD/shipping fee, attempt count, timestamps and status. `shipment_id` is the PK; non-null `tracking_code` is unique; `shipment_type` is `OUTBOUND` or `RETURN`. |
| `processed_carrier_webhooks` | Idempotency ledger keyed by `event_id`, with `processed_at`. Standalone table. |
| `shipment_events` | Tracking/audit history per shipment. `event_id` is the PK; `shipment_id` references `shipments` with cascade delete. |
| `shipment_items` | SKU and quantity included in a shipment. Composite PK `(shipment_id, sku_id)`; `shipment_id` references `shipments` with cascade delete; quantity must be positive. |

## Ports and events

### Inbound ports and events

| Caller | Inbound port | Inbound event | Purpose |
|---|---|---|---|
| Ordering | `ShippingFulfillmentPort` | — | Quote, create/register shipments, query shipment state and cancel. |
| Ordering | `ShipmentItemQueryPort` | — | Return delivered SKU quantities for review eligibility. |
| Inventory | `WarehouseAddressValidationPort` | — | Validate warehouse pickup geography against GHN. |
| Ordering | — | `OrderCancelledIntegrationEvent` | Cancel open, cancellable outbound shipments with the carrier. |

### Outbound ports and events

| Destination | Outbound port / publisher | Outbound event | Purpose |
|---|---|---|---|
| Identity | `AddressLookupPort` | — | Resolve geography codes/names to canonical address data. |
| Catalog | `CatalogQueryPort` | — | Resolve parcel dimensions and product data for quote/shipment creation. |
| Catalog | `MerchantQueryPort` | — | Resolve merchant ownership and merchant details. |
| Catalog | `MerchantOwnershipVerifierPort` | — | Enforce merchant ownership in rest/session support. |
| Inventory | `WarehousePickupQueryPort` | — | Read pickup addresses from Inventory warehouses. |
| Ordering | `OrderQueryPort` | — | Read order summary and ownership for shipment creation. |
| Ordering | `ReturnLookupPort` | — | Read approved return details before creating a reverse pickup. |
| GHN | `CarrierClient` | — | Quote, create, label, cancel, poll details and register return pickups. |
| Payment | `ShippingIntegrationEventPublisherPort` | `ShipmentRegisteredIntegrationEvent` | Create a COD reconciliation record for COD orders. |
| Ordering | `ShippingIntegrationEventPublisherPort` | `ShipmentDispatchedIntegrationEvent` | Move the order to `SHIPPED` and commit stock. |
| Ordering, Notification, Promotion | `ShippingIntegrationEventPublisherPort` | `ShipmentDeliveredIntegrationEvent` | Complete order delivery; Notification notifies; Promotion grants late-delivery compensation when late. |
| Ordering, Notification | `ShippingIntegrationEventPublisherPort` | `ShipmentDeliveryFailedIntegrationEvent` | Track failed attempts; Ordering cancels/refunds after the threshold; Notification alerts the buyer. |
| Ordering, Notification | `ShippingIntegrationEventPublisherPort` | `ShipmentReturnedIntegrationEvent` | Carrier-return cancellation/refund flow; Notification alerts the merchant. |
| Ordering | `ShippingIntegrationEventPublisherPort` | `ShipmentCancelledIntegrationEvent` | Record a cancelled outbound shipment. |

## Configuration and background work

`modules/shipping/src/main/resources/application-shipping.yml` defines:

| YAML group | What it configures |
|---|---|
| `shipping.carrier.ghn` | Base URL, API token/shop/from-origin defaults, service/payment type, required note, label print URL, webhook secret and fallback origin names/phone/address. Tokens/secrets are environment values. |
| `shipping.defaults` | Default currency and base/step parcel weight values. |
| `shipping.status-poller` | Enabled flag, fixed delay (default 60 s) and batch size (default 100). Disabled with `SHIPPING_STATUS_POLLER_ENABLED=false`. |

`ShipmentStatusPollScheduler` runs only when status polling is enabled and uses
ShedLock. The GHN client uses an HTTP connect timeout and the Resilient carrier
wrapper applies retry/circuit breakers, with a separate breaker for polling.

## Tests

Tests live under `modules/shipping/src/test`. Coverage is concentrated in these
areas:

| Area | Representative tests | What is covered |
|---|---|---|
| Address resolution and quotes | `GhnAddressResolverTest`, `GhnCarrierClientTest`, `GhnShippingAddressResolverAdapterTest`, `GhnWarehouseAddressValidationAdapterTest`, `ParcelResolverTest`, `ParcelConsolidatorTest`, `ShippingAddressControllerWebTest`, `ValidateShippingAddressUseCaseTest` | GHN catalogue aliases, province/district/ward mapping and ambiguity rejection, pickup address validation (invalid vs carrier outage), parcel lookup/grouping/consolidation, fee/lead-time calls and malformed/non-2xx carrier responses. |
| Shipment lifecycle and carrier orchestration | `ShipmentTest`, `ShipmentServiceTest`, `ShipmentCarrierOrchestratorTest`, `ShipmentPersistenceAdapterTest`, `ShippingFulfillmentAdapterTest`, `ShipmentItemQueryAdapterTest`, `ShipmentResultMapperTest`, `ShipmentDimensionsTest` | Per-consignment creation, COD/fee placement on the first shipment, idempotent registration/label/cancel, warehouse pickup origin, ownership/viewer checks, status transitions, event publication and persistence mapping. |
| Webhooks and status polling | `GhnCarrierWebhookSecurityPolicyTest`, `ShippingWebhookControllerWebTest`, `ShipmentServiceTest`, `GhnStatusMapperTest`, `ShipmentStatusPollWorkerTest`, `ShipmentStatusApplierTest`, `ResilientCarrierClientTest` | Shared-secret and HMAC/timestamp validation, raw payload parsing, idempotency-port invocation, status application for callback types, retry/failure events, GHN mapping, poll worker isolation and carrier retry/circuit-breaker behavior (including separate poll breaker). |
| Events and contracts | `ShippingIntegrationEventPublisherTest`, `OrderLifecycleListenerTest`, `ShippingFulfillmentAdapterTest`, `ShipmentItemQueryAdapterTest` | Outbound shipment event payloads, cancellation of open shipments on order cancellation, and contract adapter mapping. |
| REST controllers and configuration | `ShipmentControllerWebTest`, `ShippingWebhookControllerWebTest`, `ShippingAddressControllerWebTest`, `GhnPropertiesTest`, `SpringShippingDefaultsPolicyTest` | Request validation, merchant/owner/viewer mapping, response envelopes and not-found/forbidden mapping; GHN property binding and default currency/weight policy. |

## Local delivery-state demo

Use this procedure only for local demo/report screenshots. On a real deployment,
let GHN call the webhook after the carrier reports a status change.

### Preconditions

- A merchant has confirmed an order; it is `PREPARING` and has a GHN shipment.
- Backend is running at `http://localhost:8080`.
- `GHN_WEBHOOK_SECRET` is configured, for example `dev-webhook-secret`; restart
  the backend after changing the local environment file.
- Obtain the shipment `trackingCode` from the merchant order detail or
  `GET /api/v1/shipping/shipments/by-order/{orderId}`.

### Mark delivered

The callback is public and authenticates with the configured webhook secret.
Send a unique event ID for every status change, replacing the example value on
each call:

```http
POST http://localhost:8080/api/v1/shipping/webhooks/carrier
Content-Type: application/json
X-Webhook-Secret: dev-webhook-secret
X-Event-Id: demo-delivered-7f3c2a9b4e1d4c8ab6f0d2e3a4b5c6d7

{
  "trackingCode": "LYP3GE",
  "type": "DELIVERED",
  "statusDesc": "Delivered (demo)"
}
```

PowerShell example:

```powershell
$eventId = "demo-delivered-" + [guid]::NewGuid().ToString("N")
$body = @{
  trackingCode = "LYP3GE"
  type         = "DELIVERED"
  statusDesc   = "Delivered (demo)"
} | ConvertTo-Json -Compress

Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/api/v1/shipping/webhooks/carrier" `
  -Headers @{
    "X-Webhook-Secret" = "dev-webhook-secret"
    "X-Event-Id"       = $eventId
  } `
  -ContentType "application/json" `
  -Body $body
```

The shipment becomes `DELIVERED`; the order advances through `SHIPPED` and
becomes `COMPLETED` when all its shipments are delivered. Check the merchant
order detail or `GET /api/v1/ordering/orders/{orderId}`.

To show the in-transit state first, send `PICKED_UP` and then `DELIVERED`, using
a different `X-Event-Id` for each callback. Reusing the ID makes the later event
a duplicate.

### Failed delivery and return

- Failures 1–2 update shipment state and allow carrier retry.
- The third failed attempt or a `RETURNED` callback starts Ordering's carrier
  return handling.
- The order is cancelled as `RETURNED_TO_SENDER`; prepaid orders get a
  goods-only refund, COD orders are not refunded, and stock adjustment is manual.
- Refund failures remain in compensation retry state.

The callback may include `currentLocation`, `statusDesc`, `shipperName`,
`shipperPhone`, `signatureUrl`, `reason` and `warehouseId` in addition to
`trackingCode` and `type`.

### Production callback authentication

The webhook accepts the demo shared-secret header and the production
`X-Webhook-Signature` plus `X-Webhook-Timestamp` HMAC-SHA256 scheme. The
signature covers `timestamp + "." + rawBody`; timestamps outside five minutes
are rejected. A configured `X-Event-Id` is the provider's idempotency key; if it
is absent, the backend derives the ID from the raw body. If
`GHN_WEBHOOK_SECRET` is empty, the webhook is rejected. Never use the local demo
secret in a deployed environment.
