# 09. Recommendation

**Gradle module:** `:modules:recommendation`

## Boundary

Recommendation owns behavioral interactions, user affinity profiles, item
similarity, product popularity and erased-user tombstones. It does not own
catalog products, prices, inventory quantities or flash-sale campaigns;
those are read through contracts. Recommendation does not write another
module's records.

```mermaid
flowchart TB
    Clients[Buyer / storefront / module events] --> Intake[Recommendation REST adapters and event listeners]
    Intake --> App[Recommendation application services]

    subgraph Storage[Module-owned storage]
        DB[(Recommendation PostgreSQL)]
        Cache[(Two-tier cache)]
    end

    subgraph External[External dependencies]
        Catalog[Catalog / Inventory / Ordering / Promotion modules]
    end

    subgraph Shared[Shared contracts]
        Contracts[Behavioral and account-deletion contracts]
    end

    App --> DB
    App --> Cache
    App --> Catalog
    App --> Contracts
```

## Serving flow

`RecommendationService` exposes home feed, similar products, also-bought, cart
suggestions and trending. Candidate generation combines collaborative,
content/affinity and popularity signals. `ColdStartPolicy` selects popularity-
only, content-only or hybrid weights from profile maturity. Results are scored,
hydrated from Catalog and capped for flash-sale share so sale items do not
dominate a slate. Empty/weak results fall back to trending.

```mermaid
sequenceDiagram
    participant Caller as Storefront or API
    participant Read as RecommendationReadService
    participant Cache as Two-tier cache
    participant Rank as RecommendationService
    participant Catalog as Catalog port
    participant Stock as Inventory availability port
    participant Flash as FlashSaleQueryPort

    Caller->>Read: home feed / similar / cart suggestions
    Read->>Cache: lookup cached slate
    alt cache miss
        Read->>Rank: generate ranked product IDs
        Rank->>Flash: load active flash sales for candidates
        Rank-->>Read: ranked candidates with reasons
        Read->>Cache: store ranked result
    end
    Read->>Catalog: hydrate product attributes
    Read->>Stock: filter available SKUs
    Read-->>Caller: recommendation items
```

Availability is checked after ranking and outside the cache so cached slates do
not freeze stock. If the Inventory availability call fails, the adapter logs a
warning and serves the candidates unfiltered rather than failing the whole
storefront response.

## Interaction data and privacy

`InteractionIngestService` accepts SKU/product signals from Catalog, Ordering
and Payment events. It resolves SKU-only events to a product through
`CatalogProductAttributeQueryPort`, ignores anonymous principals, stores the
base weight and applies time decay during profile/read calculations.

- `ProductViewedIntegrationEvent` -> `VIEW`
- `SearchPerformedIntegrationEvent` -> `SEARCH`
- `WishlistItemAddedIntegrationEvent` -> `WISHLIST_ADD`
- `CartItemAddedIntegrationEvent` -> `CART_ADD`
- `OrderPlacedIntegrationEvent` -> `ORDER_PLACED` for each ordered SKU
- `PaymentPaidIntegrationEvent` -> `PURCHASE` for purchased order SKUs

`PaymentPaidIntegrationEvent` has a listener here, but Payment currently
publishes `PaymentCapturedIntegrationEvent` and has no active producer for
`PaymentPaid`; purchase events therefore are not ingested through this path in
the current wiring.

Interactions deduplicate on `source_event_id` so at-least-once outbox delivery
does not double-count. Ingest and account erasure serialize per user with a
user lock. `AccountDeletedIntegrationEvent` marks an erased-user tombstone,
deletes that user's interactions and affinity profile, and prevents late or
replayed events from recreating personal behavioral data. Aggregate similarity
and popularity data remain because they are not tied to one user.

Pruning older interactions removes stale rows and derived signals for affected
users/products and invalidates relevant cache entries after commit. Do not log
the interacted product above debug level.

## API and data

Routes are under `/api/v1/recommendations`:

| Route | Purpose |
|---|---|
| `GET /home` | Optional-authentication home feed; anonymous callers receive trending. |
| `GET /products/{productId}/similar` | Related products for a product. |
| `GET /products/{productId}/also-bought` | Products frequently bought with the product. |
| `GET /cart/suggestions?skuIds=...` | Authenticated complementary cart suggestions. |

There is no endpoint for recording interactions; client traffic cannot write
another user's history.

`V7.0__init_recommendation_schema.sql` creates five tables. The schema declares
no foreign keys; product and user IDs are cross-module values.

```mermaid
erDiagram
    recommendation_interactions {
        varchar interaction_id PK
        varchar user_id
        varchar product_id
        varchar interaction_type
        numeric weight
        varchar source_event_id
        varchar keyword
        timestamptz occurred_at
    }
    recommendation_user_profiles {
        varchar user_id PK
        jsonb category_affinities
        jsonb brand_affinities
        int interaction_count
        timestamptz refreshed_at
    }
    recommendation_item_similarity {
        varchar product_id PK
        varchar similar_product_id PK
        numeric score
        int co_occurrence
    }
    recommendation_popularity {
        varchar product_id PK
        numeric popularity_score
        bigint view_count
        bigint purchase_count
    }
    recommendation_erased_users {
        varchar user_id PK
        timestamptz erased_at
    }
```

| Table | What it stores and key relationships |
|---|---|
| `recommendation_interactions` | Immutable interaction log: user, product/SKU-resolved product, interaction type, base weight, occurrence time, source event ID, category/brand/keyword facets. `interaction_id` is the PK; partial unique index on source event ID/user/product/type deduplicates outbox delivery. |
| `recommendation_user_profiles` | One affinity profile per user: category/brand affinities, price band, interaction count and last refresh. `user_id` is the PK. |
| `recommendation_item_similarity` | Directed product-to-similar-product scores from co-occurrence. Composite PK `(product_id, similar_product_id)`; products must differ; score is between 0 and 1. |
| `recommendation_popularity` | Per-product popularity score and view/purchase counts. `product_id` is the PK. |
| `recommendation_erased_users` | Erasure marker per user so late events and rebuilds cannot recreate behavioral data. `user_id` is the PK. |

## Ports and events

### Inbound ports and events

| Caller | Inbound port | Inbound event | Purpose |
|---|---|---|---|
| Catalog | — | `ProductViewedIntegrationEvent` | Record view. |
| Catalog | — | `SearchPerformedIntegrationEvent` | Record search facets and keyword. |
| Catalog | — | `WishlistItemAddedIntegrationEvent` | Record wishlist addition. |
| Ordering | — | `CartItemAddedIntegrationEvent` | Record cart addition. |
| Ordering | — | `OrderPlacedIntegrationEvent` | Record ordered SKUs. |
| Payment | — | `PaymentPaidIntegrationEvent` | Listener records purchases; no producer is currently wired in Payment. |
| Identity | — | `AccountDeletedIntegrationEvent` | Erase behavioral data and retain an opaque erasure tombstone. |

### Outbound ports

| Destination | Outbound port | Purpose |
|---|---|---|
| Catalog | `CatalogProductAttributeQueryPort` | Resolve SKU to product, load published attributes and candidate products. |
| Inventory | `StockAvailabilityQueryPort` | Filter ranked candidates to SKUs available in at least one warehouse. |
| Ordering | `OrderQueryPort` | Read order lines for the purchase interaction. |
| Promotion | `FlashSaleQueryPort` | Identify active flash sales for slate capping. |

Recommendation does not publish a shared integration event in the current
codebase; schedulers update local derived tables and caches.

## Background processing and configuration

`modules/recommendation/src/main/resources/application-recommendation.yml`
defines:

| YAML group | What it configures |
|---|---|
| `recommendation.serving` | Seed lookback/limit, page size, max flash-sale share, category candidate overshoot. |
| `recommendation.weights` | Base weights and half-lives for view, search, wishlist, cart, order and purchase signals. |
| `recommendation.ranking`, `cold-start` | Collaborative/content/popularity and affinity/price-fit weights; cold-start thresholds. |
| `recommendation.profile`, `similarity`, `popularity` | Lookback windows, affinity limits, co-occurrence threshold, neighbour count. |
| `recommendation.retention` | Maximum interaction age (180 days by default). |
| `recommendation.execution` | Compute timeout (900 s) and upsert batch size. |
| `recommendation.scheduling.*` | Enable flags, fixed delays and batch sizes for each offline job. |
| `recommendation.cache.*` | L1/L2 TTLs and capacities for home, similar and trending slates. |

| Scheduler | Default schedule | Purpose |
|---|---|---|
| `ProfileRefreshScheduler` | Every 15 minutes, enabled | Rebuilds stale user affinity profiles in batches. |
| `ItemSimilarityScheduler` | Hourly, enabled | Rebuilds co-occurrence similarity from the similarity lookback window. |
| `PopularityScheduler` | Every 15 minutes, enabled | Rebuilds popularity scores from the popularity lookback window. |
| `InteractionPruneScheduler` | Daily, enabled | Deletes interactions older than retention in bounded batches and invalidates derived/cache data. |

Heavy rebuilds use bounded batches, longer validated transaction timeouts and
ShedLock to avoid overlapping instances.

## Tests

Tests live under `modules/recommendation/src/test`. Coverage is concentrated in
these areas:

| Area | Representative tests | What is covered |
|---|---|---|
| Interaction ingest and listeners | `InteractionIngestServiceTest`, `InteractionEventListenerTest`, `InteractionPersistenceAdapterTest`, `InteractionPersistenceAdapterIntegrationTest`, `UserInteractionTest` | Product/SKU resolution, anonymous and blank-user ignoring, unresolvable SKU handling, base-weight storage, fallback timestamp, source-event dedupe, search facets, per-user lock and erased-account dropping, listener mapping from catalog/order/payment events. |
| Erasure and retention | `InteractionRetentionServiceTest`, `AccountLifecycleListenerTest`, `InteractionPruneSchedulerTest` | Erasure tombstone, deletion of interactions and profile, cache eviction after commit, batch pruning with invalidation of affected profiles/similarity/popularity/cache, and scheduler failure counting. |
| Candidate generation and ranking | `CandidateGenerationServiceTest`, `RecommendationServiceTest`, `RecommendationReadServiceTest`, `ColdStartPolicyTest`, `HybridRankingPolicyTest`, `AffinityScoreTest`, `InteractionWeightTest`, `SignalAggregateTest`, `RecommendationSlateTest`, `UserAffinityProfileTest` | Signal weights/decay, collaborative/content/popularity blends, cold-start and fallback behavior, owned-item/basket exclusions, product-surface neighbour handling, new-arrival top-up, over-fetch caps, flash-sale share capping, hydration/availability filtering, cache behavior and reason labels. |
| Offline services and schedulers | `ProfileRefreshServiceTest`, `ProfileRefreshSchedulerTest`, `ItemSimilarityServiceTest`, `ItemSimilaritySchedulerTest`, `PopularityServiceTest`, `PopularitySchedulerTest` | Stale-profile selection/refresh, co-occurrence rebuild/neighbour caps, popularity rebuild, scheduled job error handling and lock-oriented execution behavior. |
| Cache, policies and configuration | `TwoTierRecommendationCacheAdapterTest`, `RecommendationPolicyConfigTest`, `RecommendationPropertiesValidationTest` | Cache get/put/eviction behavior, property validation and bound/derived policy values. |
| REST controller | `RecommendationControllerWebTest` | Optional authentication for home feed, limit bounds/overflow rejection, cart-suggestion basket requirement, internal SKU hiding and response envelope mapping. |
