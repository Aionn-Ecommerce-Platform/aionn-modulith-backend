# 07. Promotion

**Gradle module:** `:modules:promotion`

## Boundary

Promotion owns campaigns, platform/shop vouchers, user voucher entitlements,
flash-sale registrations and allocations, promotional banners and campaign
analytics. Ordering consumes vouchers and flash-sale capacity through promotion
ports. Catalog, Ordering and Recommendation read active flash-sale offers
through `FlashSaleQueryPort`.

```mermaid
flowchart TB
    Clients[Buyer / merchant / admin APIs] --> REST[Promotion REST adapters]
    REST --> App[Promotion application services]

    subgraph Storage[Module-owned storage]
        DB[(Promotion PostgreSQL)]
    end

    subgraph Ports[Provider ports]
        Catalog[Catalog query ports]
        Cloudinary[Cloudinary media-signature port]
    end

    subgraph Shared[Shared contracts]
        Contracts[Promotion contracts and integration events<br/>voucher, flash-sale, follower notifications]
    end

    App --> DB
    App --> Catalog
    App --> Cloudinary
    App --> Contracts
```

## Main flows

### Campaigns and vouchers

`PromotionCampaignService` creates and transitions campaigns. Campaign status is
`DRAFT -> SCHEDULED -> RUNNING -> ENDED`, with `CANCELLED` as an alternate end
state. Voucher codes are unique. Platform vouchers belong to a campaign and use
the campaign's budget currency. Shop vouchers belong to a merchant and do not
use a campaign. Voucher types are `ORDER_DISCOUNT` and `FREE_SHIPPING`; scopes
are `PLATFORM` and `SHOP`.

`VoucherService` owns user voucher lifecycle:

```mermaid
stateDiagram-v2
    [*] --> CLAIMED: claim or grant
    CLAIMED --> RESERVED: reserve for order
    CLAIMED --> EXPIRED: validity expires
    RESERVED --> APPLIED: consume at checkout
    RESERVED --> RELEASED: validate/release, cancel or TTL expiry
    RESERVED --> EXPIRED: validity expires
    APPLIED --> RELEASED: order cancellation
    RELEASED --> RESERVED: re-reserve while still valid
    EXPIRED --> [*]
```

- Claim locks the voucher slot and user claim, applies per-user limits, and
  rejects a repeated claim by the same user for the same code with
  `USER_VOUCHER_ALREADY_CLAIMED`. Grant returns the existing entitlement when
  the user/code or entitlement key already exists.
- Reserve checks campaign/order-value/category conditions and the voucher's
  minimum spend. The same order replay is idempotent; another order holding the
  voucher is rejected.
- Apply checks the reservation belongs to the order, the campaign is running,
  the currency matches and the discount is positive and no greater than the
  voucher value. It consumes the voucher slot and campaign budget.
- Release handles both reserved and applied vouchers, decrementing the correct
  slot counter.
- The scheduled auto-release worker calls `release("expired", ...)` on expired
  `RESERVED` entitlements, moving them to `RELEASED` and returning the slot to
  the pool so a still-valid entitlement can be reserved again.

Ordering calls `VoucherApplyPort` inside checkout. `VoucherApplyAdapter.apply`
can claim a voucher on first use, checks merchant scope and campaign conditions,
reserves then consumes the slot, and decrements campaign budget. `release`
releases the user's applied/reserved voucher for a cancelled order.

### Flash sales and banners

Merchants submit flash-sale registrations to a `FLASH_SALE` campaign. The
service checks merchant ownership of the SKU through `PricingQueryPort` and
rejects duplicates for the campaign/SKU. Admins approve or reject; merchants may
cancel pending registrations. Status is `PENDING -> APPROVED/REJECTED/CANCELLED`.

`FlashSaleQueryAdapter` exposes active approved SKUs/products to Catalog,
Ordering and Recommendation. Reservation uses conditional SQL against
`flash_sale_registrations` and the running campaign, then stores an allocation
per order/registration. Repeating the same order allocation is idempotent;
capacity violations raise `CapacityExceededException`. Release decrements sold
count and marks allocations released. Banners are an admin content surface with
Cloudinary-signed uploads.

### Promotion notifications and compensation

- When a shop voucher is issued or a flash sale is approved,
  `MerchantFollowerPromotionListener` publishes
  `MerchantFollowerNotificationIntegrationEvent` for the merchant so
  Notification can alert followers.
- `OrderLifecycleListener` releases vouchers reserved/applied to a cancelled
  order.
- `LateDeliveryCompensationListener` grants voucher `LATEDELIVERY15K` when
  `ShipmentDeliveredIntegrationEvent.lateDelivery()` is true, using
  `order-<orderId>` as the entitlement key for idempotency.

## API surface

| Route group | Purpose |
|---|---|
| `/api/v1/promotions/campaigns` | Admin campaign creation/transitions/conditions and campaign-voucher issuance; campaign/voucher lists. |
| `/api/v1/promotions/vouchers` | Public voucher summary; user claim/reserve/apply/release/list; admin grant. |
| `/api/v1/promotions/shop-vouchers` | Merchant shop-voucher issue/list/toggle and analytics; public merchant voucher views. |
| `/api/v1/promotions/flash-sales` | Merchant flash-sale registration/own list; admin approval/rejection/list; public active sale/slots. Disabled when `promotion.flash-sale.enabled=false`. |
| `/api/v1/promotions/banners` | Public active banners and admin CRUD. |
| `/api/v1/promotions/media/upload-signatures` | Signed banner upload parameters. |

Admin campaign/flash-sale decisions require `SYSTEM_ADMIN`; merchant voucher
and flash-sale operations require `MERCHANT` and ownership. User voucher
operations require authentication and ownership.

## Data model

`V8.0__init_promotion_schema.sql` creates the promotion tables. Declared FKs
connect campaigns to vouchers and flash-sale registrations, vouchers to user
vouchers, and allocations to registrations. User, merchant, product, SKU and
order IDs from other modules are stored as values.

```mermaid
erDiagram
    promotion_campaigns ||--o{ vouchers : issues
    vouchers ||--o{ user_vouchers : entitlement
    promotion_campaigns ||--o{ flash_sale_registrations : contains
    flash_sale_registrations ||--o{ flash_sale_allocations : allocates

    promotion_campaigns {
        varchar campaign_id PK
        varchar type
        numeric budget
        numeric budget_remaining
        varchar currency
        varchar status
        timestamptz start_date
        timestamptz end_date
    }
    vouchers {
        varchar voucher_code PK
        varchar campaign_id FK
        numeric discount_amount
        varchar currency
        int usage_limit
        int used_count
        int reserved_count
        varchar scope
        varchar type
        varchar merchant_id
    }
    user_vouchers {
        varchar user_voucher_id PK
        varchar voucher_code FK
        varchar user_id
        varchar entitlement_key
        varchar status
        varchar reserved_order_id
        timestamptz reserved_expires_at
    }
    promotion_banners {
        varchar banner_id PK
        varchar title
        varchar image_url
        varchar image_public_id
        int display_order
        boolean active
    }
    flash_sale_registrations {
        varchar registration_id PK
        varchar campaign_id FK
        varchar merchant_id
        varchar product_id
        varchar sku_id
        numeric sale_price
        int sale_stock
        int sold_count
        varchar status
    }
    flash_sale_allocations {
        varchar order_id PK
        varchar registration_id PK, FK
        int quantity
        timestamptz released_at
    }
```

| Table | What it stores and key relationships |
|---|---|
| `promotion_campaigns` | Campaign type, budget/remaining budget, currency, validity window, creator, status, minimum spend, category conditions and claim/use limits. `campaign_id` is the PK; dates and remaining budget are constrained. |
| `vouchers` | Voucher code, campaign/merchant ownership, discount amount/currency, usage limit and used/reserved counters, validity window, scope and type. `voucher_code` is the PK; `campaign_id` references `promotion_campaigns`; scope/campaign/merchant consistency and counters are constrained. |
| `user_vouchers` | Per-user entitlement, reservation order/expiry, applied amount/currency and timestamps. `user_voucher_id` is the PK; `voucher_code` references `vouchers`; unique index on `(user_id, voucher_code, entitlement_key)`. |
| `promotion_banners` | Banner title, image/link, Cloudinary public ID, display order and active flag. `banner_id` is the PK. |
| `flash_sale_registrations` | Merchant/SKU flash-sale offer, sale price/stock, sold count, approval status and decision metadata. `registration_id` is the PK; `campaign_id` references `promotion_campaigns`; `(campaign_id, sku_id)` is unique; sold count cannot exceed stock. |
| `flash_sale_allocations` | Quantity reserved by an order for a flash-sale registration, with optional release timestamp. Composite PK `(order_id, registration_id)`; `registration_id` references `flash_sale_registrations`. |

## Ports and events

### Inbound ports and events

| Caller | Inbound port | Inbound event | Purpose |
|---|---|---|---|
| Ordering | `VoucherApplyPort` | — | Apply/validate a voucher during checkout and release a voucher for an order. |
| Ordering, Catalog, Recommendation | `FlashSaleQueryPort` | — | Read active offers/campaigns and reserve/release order allocations. |
| Ordering | — | `OrderCancelledIntegrationEvent` | Release voucher entitlements reserved or applied to the cancelled order. |
| Shipping | — | `ShipmentDeliveredIntegrationEvent` | Grant the late-delivery compensation voucher when delivery is late. |

### Outbound ports and events

| Destination | Outbound port / publisher | Outbound event | Purpose |
|---|---|---|---|
| Catalog | `MerchantQueryPort` | — | Resolve merchant ownership for shop vouchers and flash-sale registration. |
| Catalog | `MerchantDirectoryQueryPort` | — | Read merchant-directory data for promotion views. |
| Catalog | `PricingQueryPort` | — | Validate SKU ownership and current price for flash-sale approvals. |
| Catalog | `ProductDirectoryQueryPort` | — | Resolve products by name for promotion targeting/search. |
| Cloudinary | `PromotionMediaUploadSignatureProviderPort` | — | Sign promotional banner uploads. |
| Notification | `IntegrationEventPublisher` | `MerchantFollowerNotificationIntegrationEvent` | Notify merchant followers about a new shop voucher or approved flash sale. |

Internal domain events such as `VoucherIssued`, `VoucherClaimed`,
`VoucherReserved`, `VoucherApplied`, `VoucherReleased` and `FlashSaleApproved`
are published through the shared event bus inside the module; only
`MerchantFollowerNotificationIntegrationEvent` leaves Promotion as a shared
integration event in this codebase.

## Configuration and background work

`modules/promotion/src/main/resources/application-promotion.yml` defines:

| YAML group | What it configures |
|---|---|
| `promotion.defaults` | Default currency for promotion amounts. |
| `promotion.limits` | Max list/registration/active flash-sale sizes, top-voucher limit and per-user daily/active voucher limits. |
| `promotion.flash-sale.enabled` | Enables flash-sale endpoints/features; default `true`. |
| `promotion.scheduler` | Enable campaign transitions, delay (default 30 s) and batch size (100). |
| `promotion.voucher` | Reservation TTL (default 900 s) and auto-release enable flag, delay (30 s) and batch size (100). |
| `promotion.media` | Media provider and Cloudinary banner folder. |

| Worker | Schedule / condition | Purpose |
|---|---|---|
| `CampaignStatusScheduler` | Fixed delay from `promotion.scheduler.delay-ms`; enabled by default | Activates due scheduled campaigns and ends running campaigns past their end date. |
| `VoucherAutoReleaseScheduler` | Fixed delay from `promotion.voucher.auto-release.delay-ms`; enabled by default | Releases expired reserved user vouchers through `VoucherAutoReleaseWorker`, one fresh transaction per voucher. |

## Tests

Tests live under `modules/promotion/src/test`. Coverage is concentrated in these
areas:

| Area | Representative tests | What is covered |
|---|---|---|
| Campaigns and voucher definitions | `PromotionCampaignServiceTest`, `PromotionCampaignTest`, `VoucherTest`, `PromotionCampaignControllerWebTest` | Campaign create/activate/end/cancel/conditions, scheduled transitions and invalid-transition skipping, voucher duplicate-code and currency rules, campaign/voucher policy and controller validation. |
| User voucher lifecycle | `VoucherServiceTest`, `UserVoucherTest`, `ShopVoucherServiceTest`, `VoucherControllerWebTest`, `ShopVoucherControllerWebTest` | Claim/grant idempotency and entitlement keys, daily/active-wallet limits, claim share/campaign condition checks, reservation TTL and same-order idempotency, cross-order rejection, apply/budget consumption, release/expiry paths, merchant shop-voucher ownership and analytics. |
| Checkout voucher and flash-sale adapters | `VoucherApplyAdapterTest`, `FlashSaleQueryAdapterTest`, `FlashSaleServiceTest`, `FlashSaleRegistrationTest`, `FlashSaleControllerWebTest` | Checkout-time voucher claim/reserve/apply/release compensation and campaign budget, active offer lookup, allocation reserve/release capacity checks, merchant SKU ownership, duplicate registration, approval/reject/cancel, storefront pagination and flash-sale policy limits. |
| Banners and media | `PromotionBannerServiceTest`, `PromotionBannerTest`, `PromotionBannerControllerWebTest`, `PromotionMediaControllerWebTest`, `CloudinaryPromotionMediaUploadSignatureProviderTest`, `VoucherAnalyticsServiceTest` | Banner CRUD/validation/paging, public active list, signed upload parameters, Cloudinary folder/signing behavior and voucher analytics aggregation. |
| Events and scheduled release | `LateDeliveryCompensationListenerTest`, `VoucherAutoReleaseWorkerTest`, `VoucherApplyAdapterTest` | Late-delivery voucher grant with order entitlement, expiry worker single-item transactions/status guard and checkout release behavior. |
| Domain, persistence and configuration | Domain model tests, persistence adapter tests, policy tests and `*ControllerWebTest` classes | Voucher/campaign invariants, entity mapping, merchant/catalog query adapters, validation, response envelopes and authorization plumbing. |
