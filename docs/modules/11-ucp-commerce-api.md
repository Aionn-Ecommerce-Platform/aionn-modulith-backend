# 11. UCP Commerce API

**Gradle module:** `:modules:ucp-commerce-api`

## Boundary

This module is the backend boundary for the standalone `aionn-ucp` service. It
adapts internal HTTP calls to shared commerce contracts and forwards order
events to UCP. It owns no business rules and no persistent tables.

```mermaid
flowchart TB
    UCP[aionn-ucp service / ordering events] --> Filter[UcpInternalTokenFilter / event forwarder]
    Filter --> App[UCP REST controllers and event forwarding]

    subgraph Commerce[Shared commerce contracts]
        Catalog[Catalog / Pricing / Cart contracts]
        Checkout[Checkout quote / order placement / order snapshot contracts]
    end

    subgraph Identity[Shared identity contracts]
        IdentityContracts[Address / agent credential / role contracts]
    end

    subgraph External[External service]
        EventUrl[UCP event URL]
    end

    App --> Catalog
    App --> Checkout
    App --> IdentityContracts
    App --> EventUrl
```

## Authentication

All routes under `/internal/ucp/` are protected by `UcpInternalTokenFilter`,
which compares `X-Internal-Token` in constant time against the configured token.
A missing/blank configured token or mismatched header returns `401`. This is a
service-to-service API; never expose the token to a browser client.

Agent authentication is separate: `POST /agents/authenticate` also requires the
UCP caller's `X-UCP-Api-Key`, which is validated by `AgentCredentialPort`.

`/internal/ucp/auth/me` reads the Spring Security authentication and returns its
name and authorities. It returns `401` for an anonymous/unauthenticated
principal.

## API surface

| Route | Contract |
|---|---|
| `POST /catalog/search` | `CatalogQueryPort.search` |
| `GET /catalog/{id}` | Product/SKU lookup by product or SKU ID |
| `POST /catalog/lookup` | Batch product/SKU lookup |
| `POST /pricing/resolve` | Current SKU pricing |
| `GET /carts/{cartId}` | Read a cart snapshot |
| `POST /carts/{cartId}` | Save cart items for a user |
| `DELETE /carts/{cartId}?userId=...` | Clear a user's cart |
| `POST /checkout/quote` | Shipping/discount/total quote |
| `POST /orders/headless` | Place a headless order through Ordering |
| `GET /orders/{orderId}` | Read an order snapshot |
| `GET /address/resolve` | Resolve country/province/locality names to codes |
| `POST /agents/authenticate` | Validate a UCP agent API key |
| `GET /users/{userId}/roles/{role}` | Check whether the user has an Identity-owned role |
| `GET /auth/me` | Return the authenticated internal caller and authorities |

The controllers only map request/response; validation and business rules stay in
the owning modules.

## Event forwarding

`UcpOrderEventForwarder` listens for five Ordering events and posts a normalized
payload to `internal.ucp.event-url` with `X-Internal-Token`.

| Event | Forwarded `eventType` |
|---|---|
| `OrderPlacedIntegrationEvent` | `order.placed` |
| `OrderApprovedIntegrationEvent` | `order.approved` |
| `OrderShippedIntegrationEvent` | `order.shipped` |
| `OrderCompletedIntegrationEvent` | `order.completed` |
| `OrderCancelledIntegrationEvent` | `order.cancelled` |

```mermaid
sequenceDiagram
    participant Outbox as Shared outbox dispatcher
    participant Forwarder as UcpOrderEventForwarder
    participant UCP as UCP event URL

    Outbox->>Forwarder: order integration event
    Forwarder->>Forwarder: build eventId, eventType, orderId, payload
    Forwarder->>UCP: POST event with X-Internal-Token
    alt 2xx or unfollowed 3xx
        Forwarder-->>Outbox: listener completes
        Outbox->>Outbox: mark event published
    else 4xx, 5xx or timeout
        Forwarder-->>Outbox: exception propagates
        Outbox->>Outbox: schedule retry with backoff or dead-letter
    end
```

Forwarding has no separate local table or queue. Durability comes from the
shared transactional outbox invoking the listener and retrying when the HTTP
post throws. The client throws on 4xx, 5xx and transport/timeout errors; a 3xx
response that the HTTP client does not follow returns normally, so the outbox
marks the event `PUBLISHED`. UCP should treat `eventId` as the idempotency key
because at-least-once delivery is possible. If `event-url` is blank, forwarding
is skipped.

HTTP timeouts are configured with defaults of 3,000 ms connect and 5,000 ms
read. The event payload is:

```json
{
  "eventId": "01...",
  "eventType": "order.placed",
  "orderId": "01...",
  "occurredAt": "2026-01-01T00:00:00Z",
  "payload": {}
}
```

Payload fields vary by event and include status plus total/currency, payment ID,
shipment ID or cancellation reason where available.

## Data and configuration

The module has no database migration or persistence adapter.

Configuration is under `internal.ucp.*`:

| Property | Purpose / default |
|---|---|
| `internal.ucp.token` | Required shared token for `/internal/ucp/**`. Production startup rejects a blank token. |
| `internal.ucp.event-url` | UCP event receiver; blank disables forwarding. |
| `internal.ucp.connect-timeout-ms` | RestClient connect timeout, default 3000. |
| `internal.ucp.read-timeout-ms` | RestClient read timeout, default 5000. |

`UcpInternalProductionValidator` rejects a missing internal token when the `prod`
profile is active. It also validates that event forwarding has the token
available.

## Tests

There are currently no test sources under `modules/ucp-commerce-api/src/test`.
The token filter, route-to-contract mappings, production validator and order
event forwarding have no automated coverage in this module.
