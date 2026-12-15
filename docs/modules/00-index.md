# Module Documentation

These documents describe each backend module's boundary, main flows, data model,
ports/events, configuration, background work and tests. For the whole-system view
see [Aionn Backend Architecture](../architecture/aionn-backend-architecture.md);
for shared runtime, migrations and operational procedures see
[Backend Operations](../operations/backend-operations.md).

| # | Module | Responsibility |
|---|---|---|
| 01 | [Identity](01-identity.md) | User accounts, authentication/session lifecycle, roles, MFA, KYC, agents, consent, privacy and legal/geographic reference data. |
| 02 | [Catalog](02-catalog.md) | Merchant storefronts, products/SKUs, categories/brands/attributes, reviews, questions, wishlists, stock alerts, discovery and search index. |
| 03 | [Inventory](03-inventory.md) | Warehouses, per-SKU stock, reservations, adjustments, transfers, audits, batches and expiry. |
| 04 | [Ordering](04-ordering.md) | Carts, checkout placement, order/group-order lifecycle, cancellations, returns/refunds and durable compensation tasks. |
| 05 | [Payment](05-payment.md) | Payment methods and attempts, Stripe/VNPay gateways, refunds, transaction ledger, merchant balances, payouts, settlement and COD reconciliation. |
| 06 | [Shipping](06-shipping.md) | Address resolution, quotes, GHN shipments/return pickups, tracking events, carrier webhooks and local delivery demo. |
| 07 | [Promotion](07-promotion.md) | Campaigns, platform/shop vouchers, user entitlements, flash sales, allocations, banners and campaign expiry jobs. |
| 08 | [Notification](08-notification.md) | Templates, notification inbox/delivery records, channel senders (email/SMS/push/in-app), subscriptions, retries and analytics. |
| 09 | [Recommendation](09-recommendation.md) | Behavioural interaction ingest/retention, affinity profiles, item similarity, popularity, ranking and cached serving. |
| 10 | [Chat](10-chat.md) | Buyer/merchant/support conversations, messages, blocks, auto-reply, media signatures, STOMP realtime and presence. |
| 11 | [UCP Commerce API](11-ucp-commerce-api.md) | Internal UCP service-to-service boundary, contract mapping and order-event forwarding. |
