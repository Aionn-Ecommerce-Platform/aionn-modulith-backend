# 02. Catalog

**Gradle module:** `:modules:catalog`

## Boundary

Catalog owns merchant storefronts, sellable product definitions and discovery
data: brands, categories, attributes, products/SKUs, translations, reviews,
questions, wishlists, follows, stock alerts, browsing history and sold counters.
`sku_id` identifies a Catalog variant; warehouse quantities and reservations
belong to Inventory. Cross-module IDs are exchanged through contracts, not
foreign keys into another module's tables.

```mermaid
flowchart TB
    Clients[Buyers / merchants / admins] --> REST[Catalog REST adapters]
    REST --> App[Catalog application services]

    subgraph Storage[Module-owned storage]
        DB[(Catalog PostgreSQL)]
        Index[(Product search index<br/>OpenSearch or in-process)]
    end

    subgraph Ports[Outbound ports]
        Identity[Identity ports]
        Commerce[Inventory / Ordering / Promotion / Chat ports]
        Cloudinary[Cloudinary media-signature port]
    end

    subgraph Shared[Shared contracts]
        Contracts[Catalog ports and integration events<br/>merchant, catalog, pricing, directory]
    end

    App --> DB
    App --> Index
    App --> Identity
    App --> Commerce
    App --> Cloudinary
    App --> Contracts
```

## Main flows

### Merchant onboarding and storefront

`MerchantService.register` checks owner uniqueness, seller-term acceptance,
Identity KYC approval, province and business details, then creates a `PENDING`
merchant and grants the owner the `MERCHANT` role. Activation, suspension and
closure are administrative lifecycle actions. Their integration events update
the merchant's warehouses in Inventory. Activation checks contact phone,
accepted terms and required tax information. Shipment pickup addresses come from
Inventory warehouses rather than the storefront province.

```mermaid
sequenceDiagram
    actor Seller
    participant API as Merchant API
    participant Catalog as MerchantService
    participant Identity as Identity ports
    participant DB as Catalog database

    Seller->>API: register storefront
    API->>Catalog: RegisterMerchantCommand
    Catalog->>Identity: KycVerificationPort.isApproved
    Catalog->>Identity: AddressLookupPort.resolveProvince
    Catalog->>DB: save merchant as PENDING
    Catalog->>Identity: UserRoleCommandPort.ensureRole(MERCHANT)
    Catalog-->>API: merchant result
    API-->>Seller: PENDING storefront
```

### Product lifecycle

Product and SKU data are edited before publishing. Publishing requires at least
one SKU, a category, complete parcel dimensions and an initialized Inventory
row for every SKU; a merchant publishing directly must have an active storefront.
A merchant can submit a product for review or publish it;
admins can publish/reject submissions and take down products. Only
`ProductStatus.PUBLISHED` products are searchable.

```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> PENDING_REVIEW: submit for review
    DRAFT --> PUBLISHED: publish
    DRAFT --> HIDDEN
    DRAFT --> REJECTED
    DRAFT --> DELETED
    PENDING_REVIEW --> PUBLISHED: approve
    PENDING_REVIEW --> REJECTED: reject
    PENDING_REVIEW --> DRAFT: withdraw
    PENDING_REVIEW --> DELETED
    PUBLISHED --> HIDDEN: deactivate
    PUBLISHED --> TAKEN_DOWN: emergency takedown
    PUBLISHED --> DELETED: soft delete
    REJECTED --> DRAFT
    REJECTED --> PENDING_REVIEW
    REJECTED --> DELETED
    HIDDEN --> PUBLISHED: restore
    HIDDEN --> DRAFT
    HIDDEN --> DELETED
    DELETED --> PUBLISHED: restore
    DELETED --> HIDDEN
    DELETED --> DRAFT
    DELETED --> REJECTED
    DELETED --> PENDING_REVIEW
    TAKEN_DOWN --> [*]
```

Merchant undelete restores the status recorded at soft deletion (falling back to
`HIDDEN` when none was captured). Admin restore calls `Product.restore`, setting
the product to `PUBLISHED`, including for a deleted draft. `TAKEN_DOWN` is
terminal.

### Reviews and discovery

The module also supports product questions/merchant answers, buyer reviews and
replies, review reporting/moderation, wishlists, merchant follows, search
history and out-of-stock alerts. Catalog serves product-related recommendations;
ranking and behavioral profiles belong to `:modules:recommendation`.

## API surface

Public endpoints are grouped under `/api/v1/catalog`:

- `/products`: product/variant CRUD, publish/review/takedown, search, merchant
  listings and analytics;
- `/categories`, `/brands`, `/attribute-templates`: reference taxonomy and
  product attributes;
- `/merchants`: storefront profile, onboarding, lifecycle, follows and stats;
- `/reviews`, `/questions`: buyer contributions and moderation;
- `/wishlist`, `/search-history`: buyer discovery features;
- `/products/{productId}/variants/{skuId}/stock-alert`: back-in-stock alert
  subscribe, status and unsubscribe;
- `/media/upload-signatures`: signed product/review image uploads.

Merchant and admin operations use role checks plus ownership checks. Public
catalog reads do not imply permission to mutate a product.

## Data model

The ER diagram uses the table names and foreign keys from
`V2.0__init_catalog_schema.sql`. Cross-module user, order, SKU and collection
references are stored as IDs/JSON values; they are not database foreign keys.

```mermaid
erDiagram
    merchants ||--o{ products : owns
    brands o|--o{ products : labels
    categories o|--o{ categories : parent
    categories ||--o| attribute_templates : defines
    products ||--o{ product_variants : has
    products ||--o{ product_translations : localizes
    categories ||--o{ category_translations : localizes
    brands ||--o{ brand_translations : localizes
    products ||--o{ product_reviews : receives
    products ||--o{ product_questions : receives
    merchants ||--o{ merchant_followers : followed
    products ||--o{ wishlist_items : saved
    products ||--o{ stock_alerts : alerts

    merchants {
        varchar merchant_id PK
        varchar owner_id UK
        varchar status
        varchar business_type
    }
    categories {
        varchar category_id PK
        varchar parent_id FK
        varchar slug
        timestamptz deleted_at
    }
    brands {
        varchar brand_id PK
        varchar name
        varchar status
    }
    attribute_templates {
        varchar template_id PK
        varchar category_id FK, UK
        jsonb attributes
    }
    products {
        varchar product_id PK
        varchar merchant_id FK
        varchar brand_id FK
        jsonb category_ids
        jsonb collection_ids
        varchar status
    }
    product_variants {
        varchar sku_id PK
        varchar product_id FK
        jsonb attribute_values
        numeric price
    }
    product_translations {
        varchar product_id PK, FK
        varchar locale PK
        varchar name
    }
    category_translations {
        varchar category_id PK, FK
        varchar locale PK
        varchar name
    }
    brand_translations {
        varchar brand_id PK, FK
        varchar locale PK
        varchar name
    }
    product_reviews {
        varchar review_id PK
        varchar product_id FK
        varchar user_id
        varchar order_id
        varchar sku_id
        smallint rating
    }
    product_sold_counters {
        varchar product_id PK
        bigint sold_count
    }
    catalog_settings {
        varchar key PK
        varchar value
    }
    user_browsing_history {
        varchar user_id PK
        jsonb category_ids
        jsonb recent_searches
    }
    merchant_followers {
        varchar merchant_id PK, FK
        varchar user_id PK
    }
    wishlist_items {
        varchar user_id PK
        varchar product_id PK, FK
    }
    product_questions {
        varchar question_id PK
        varchar product_id FK
        varchar user_id
        text question
    }
    stock_alerts {
        varchar alert_id PK
        varchar product_id FK
        varchar user_id
        varchar sku_id
        timestamptz notified_at
    }
    collections {
        varchar collection_id PK
        varchar slug UK
        boolean active
    }
```

| Table | What it stores and key relationships |
|---|---|
| `merchants` | Storefront and seller onboarding/status, commission and Stripe Connect state. `owner_id` is unique; it has no FK to Identity. |
| `categories` | Self-referencing category tree. `parent_id` references `categories.category_id`; active slugs and active sibling names have uniqueness constraints. |
| `brands` | Brand profiles; names are unique case-insensitively while the brand is not deleted. |
| `attribute_templates` | One JSON attribute template per category. `category_id` is unique and references `categories`. |
| `products` | Product content, status, merchant/brand IDs, attributes, tags, images, and JSON category/collection IDs. FKs point to `merchants` and optional `brands`; category and collection IDs are JSON values. |
| `product_variants` | SKU, option values, price/currency and parcel dimensions. `sku_id` is the PK; `product_id` references `products`. |
| `product_translations` | Product name/description per locale; composite PK `(product_id, locale)` and FK to `products`. |
| `category_translations` | Category name per locale; composite PK `(category_id, locale)` and FK to `categories`. |
| `brand_translations` | Brand name/description per locale; composite PK `(brand_id, locale)` and FK to `brands`. |
| `product_reviews` | Buyer rating/content, merchant reply and moderation/report state. FK to `products`; user, order and SKU IDs have no FKs. A partial unique index prevents duplicate review per user/order/SKU when order and SKU are present. |
| `product_sold_counters` | Sold quantity by product. `product_id` is the PK; the schema declares no FK to `products`. |
| `catalog_settings` | Key/value catalog-wide settings, including the default commission rate. |
| `user_browsing_history` | One JSON-based browsing/search-history record per user; `user_id` is the PK and has no Identity FK. |
| `merchant_followers` | Merchant/user follow relation, composite PK `(merchant_id, user_id)`; only `merchant_id` has an FK. |
| `wishlist_items` | Product wishlist relation, composite PK `(user_id, product_id)`; only `product_id` has an FK. |
| `product_questions` | Product question and merchant answer state. FK to `products`; user IDs have no FK. |
| `stock_alerts` | User alerts keyed uniquely by `(user_id, sku_id)`, with a `notified_at` marker; FK to `products` only. |
| `collections` | Standalone merchandising collections with a unique slug. Product membership is stored in `products.collection_ids` JSON. |

`sku_id` is the Catalog variant identifier shared with Inventory and Ordering.

## Search and indexing

`ProductSearchIndex` selects the configured OpenSearch or in-process
implementation. Product domain events queue index updates; at startup Catalog
ensures the OpenSearch index exists (when selected) and rebuilds the index from
persisted products. Index writes are best-effort and wrapped with retry/circuit
breaker protection. A failed search query falls back to the PostgreSQL search
path.

## Ports and events

The tables show active cross-module callers, calls made by Catalog, and
integration events with in-repository consumers.

### Inbound ports and events

| Caller | Inbound port | Inbound event | Purpose |
|---|---|---|---|
| Chat, Identity, Inventory, Notification, Ordering, Payment, Promotion, Shipping | `MerchantQueryPort` | — | Resolve merchant ID/owner and Stripe Connect details. |
| Inventory, Promotion | `MerchantDirectoryQueryPort` | — | Read merchant-directory data. |
| Inventory, Ordering, Shipping | `MerchantOwnershipVerifierPort` | — | Verify that a user owns a merchant. |
| Shipping, UCP Commerce API | `CatalogQueryPort` | — | Search and retrieve product/SKU views. |
| Recommendation | `CatalogProductAttributeQueryPort` | — | Read attributes for published products. |
| Ordering, Promotion, UCP Commerce API | `PricingQueryPort` | — | Resolve SKU prices and sale-ready product data. |
| Payment | `PlatformCommissionQueryPort` | — | Read the configured platform commission rate. |
| Promotion | `ProductDirectoryQueryPort` | — | Find product IDs by name. |
| Notification | `MerchantFollowerQueryPort` | — | List followers for a merchant. |
| Inventory | — | `StockReplenishedIntegrationEvent` | Process pending stock alerts for the replenished SKU. |
| Ordering | — | `OrderCompletedIntegrationEvent` | Increment product sold counters from the order snapshot and reindex affected products. |

### Outbound ports and events

| Destination | Outbound port / publisher | Outbound event | Purpose |
|---|---|---|---|
| Identity | `AddressLookupPort` | — | Resolve seller province during merchant registration. |
| Identity | `KycVerificationPort` | — | Require approved KYC before merchant registration. |
| Identity | `UserRoleCommandPort` | — | Grant the `MERCHANT` role after storefront creation. |
| Identity | `UserProfileLookupPort` | — | Add buyer profile summaries to review and question responses. |
| Inventory | `InventoryReadinessPort` | — | Require initialized stock for every SKU before publishing. |
| Ordering | `OrderQueryPort` | — | Check open orders for review eligibility and product deletion. |
| Ordering | `OrderSnapshotQueryPort` | — | Resolve completed-order lines for sold-counter updates. |
| Ordering | `CartOperationsPort` | — | Remove deleted product SKUs from carts. |
| Promotion | `FlashSaleQueryPort` | — | Prevent deletion while the product is in an active flash sale. |
| Chat | `MerchantChatStatsPort` | — | Include chat response statistics in merchant storefront stats. |
| Cloudinary | `ProductMediaUploadSignatureProviderPort` | — | Sign product/review image uploads. |
| OpenSearch / in-process index | `ProductSearchIndex` | — | Index, remove and search product documents. |
| Recommendation | `CatalogIntegrationEventPublisherPort` | `ProductViewedIntegrationEvent` | Publish product-view interaction. |
| Recommendation | `CatalogIntegrationEventPublisherPort` | `SearchPerformedIntegrationEvent` | Publish search interaction. |
| Recommendation | `CatalogIntegrationEventPublisherPort` | `WishlistItemAddedIntegrationEvent` | Publish wishlist interaction. |
| Inventory | `IntegrationEventPublisher` | `MerchantActivatedIntegrationEvent` | Lift warehouse suspensions after merchant activation. |
| Inventory | `IntegrationEventPublisher` | `MerchantSuspendedIntegrationEvent` | Suspend warehouses with the merchant. |
| Inventory | `IntegrationEventPublisher` | `MerchantClosedIntegrationEvent` | Suspend warehouses when a merchant closes. |
| Notification | `IntegrationEventPublisher` | `MerchantFollowerNotificationIntegrationEvent` | Notify followers when a merchant publishes a product. |
| Notification | `IntegrationEventPublisher` | `ProductBackInStockIntegrationEvent` | Notify users with a pending alert for a replenished SKU. |

## Configuration and operations

`modules/catalog/src/main/resources/application-catalog.yml` defines
environment-overridable defaults:

| YAML group | What it configures |
|---|---|
| `catalog.product` | Default currency, clone suffix, bulk price-update limit, reindex page size and bestseller threshold. |
| `catalog.search` | Provider, OpenSearch endpoint/index, timeouts, analyzers/ngrams and facet limits. The YAML default provider is `opensearch`; Terraform's demo locals set `CATALOG_SEARCH_PROVIDER=in-process`. |
| `catalog.media` | Media provider and Cloudinary product/review image folders. |
| `catalog.cache.category-tree` | Category-tree L1/L2 TTLs and cache capacity. |
| `catalog.merchant-search-sync` | Page size for merchant-wide search reindexing. |

Catalog rebuilds the search index at application startup.

## Tests

Tests live under `modules/catalog/src/test`. Coverage is concentrated in these
areas:

| Area | Representative tests | What is covered |
|---|---|---|
| Merchant and storefront | `MerchantServiceTest`, `MerchantControllerWebTest`, `MerchantFollowServiceTest`, `MerchantStorefrontStatsServiceTest`, `MerchantSearchSyncListenerTest` | Registration terms/KYC/uniqueness, province resolution, activation requirements, suspend/close and open-order guards, profile updates, follows, storefront stats/chats and index sync on merchant lifecycle changes. |
| Product lifecycle | `ProductServiceTest`, `ProductDeletionServiceTest`, `ProductTest`, `ProductSlugTest`, `ProductControllerWebTest` | Ownership checks, variants/SKUs, prices and parcel dimensions, category/brand rules, publish prerequisites including Inventory readiness, moderation transitions, soft delete/restore, emergency takedown and restore, personalized/popular/related product paths. |
| Reviews, questions and buyer features | `ReviewServiceTest`, `ProductQuestionServiceTest`, `StockAlertServiceTest`, `SearchHistoryServiceTest` | Purchase eligibility and duplicate review blocking, replies/reporting/moderation/restore, question ownership and moderation, stock alert claim/notify rules and search-history limits. |
| Search index | `CatalogSearchIndexWriterTest`, `OpenSearchProductSearchIndexTest`, `InMemoryFacetProductSearchIndexTest`, `ResilientProductSearchIndexTest`, `OpenSearchConfigTest`, `CatalogIndexStartupInitializerTest`, `ProductSearchIndexUpdaterTest` | Filtering/faceting/sorting, published-only indexing, async reindex/remove events, startup sync, retry/circuit-breaker fallback and database-search fallback. |
| Persistence, contracts and providers | Persistence adapter tests, `CatalogQueryAdapterTest`, `PricingQueryAdapterTest`, `CatalogMerchantQueryAdapterTest`, `CatalogOutboundEventPublisherTest`, `CatalogIntegrationEventPublisherTest`, `CatalogSoldCounterListenerTest`, `CloudinaryProductMediaUploadSignatureProviderTest` | Entity/domain mapping, query/pricing projections, merchant directory/ownership lookups, event payload construction and consumers, sold-counter updates and Cloudinary upload signatures. |
| Policy and configuration | `SpringCatalogProductPolicyTest`, property tests, `CategoryTest`, `BrandTest`, `AttributeTemplateTest` | Default currency/limits, category tree/brand/attribute constraints and policy binding. |
| REST controllers | `ProductControllerWebTest`, `MerchantControllerWebTest`, `ReviewControllerWebTest`, `ProductQuestionControllerWebTest` and other `*ControllerWebTest` classes | Request validation, principal/ownership plumbing, response envelopes and not-found/error mapping across catalog controllers. |
