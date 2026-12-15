# 03. Inventory

**Gradle module:** `:modules:inventory`

## Boundary

Inventory owns warehouse locations and per-SKU stock by warehouse: physical and
available quantities, safety stock, lock state, reservations, adjustments,
transfers, audits, batches and expiry dates. Catalog owns SKU identity; Ordering
owns order state. These cross-module IDs are stored as values rather than
foreign keys.

```mermaid
flowchart TB
    Clients[Merchant / admin APIs] --> REST[Inventory REST adapters]
    REST --> App[Inventory application services]

    subgraph Storage[Module-owned storage]
        DB[(Inventory PostgreSQL)]
    end

    subgraph Ports[Outbound ports]
        Shipping[Shipping warehouse address validation]
        CatalogOrdering[Catalog / Ordering query ports]
    end

    subgraph Shared[Shared contracts]
        Contracts[Inventory ports and integration events<br/>reservation, restock, availability, warehouse, stock events]
    end

    App --> DB
    App --> Shipping
    App --> CatalogOrdering
    App --> Contracts
```

## Main flows

### Reservations

`StockReservationService` locks the inventory row before checking stock. A
successful reservation decreases `availableQty` while leaving `physicalQty`
unchanged; it creates a `RESERVED` reservation with a TTL. Repeated reservation
requests for the same order/SKU/warehouse return the active reservation.

```mermaid
sequenceDiagram
    participant Ordering
    participant Inventory as InventoryStockReservationPort
    participant Service as StockReservationService
    participant DB as Inventory database

    Ordering->>Inventory: reserveAll(orderId, SKU/warehouse lines, TTL)
    Inventory->>Service: reserve each line
    Service->>DB: lock (sku_id, warehouse_id)
    Service->>Service: check warehouse, lock state and available quantity
    alt reservation succeeds
        Service->>DB: reduce availableQty and save RESERVED reservation
        Inventory-->>Ordering: reservation IDs
    else stock unavailable
        Service->>DB: save failed reservation result
        Service-->>Ordering: reservation exception
        Note over Service,Ordering: StockReservationFailedIntegrationEvent is also published
    end

    Ordering->>Inventory: commit(reservationId) when order becomes SHIPPED
    Inventory->>DB: reduce physicalQty and mark COMMITTED
    Ordering->>Inventory: release(reservationId) on cancellation
    Inventory->>DB: restore availableQty and mark RELEASED
```

- **Commit:** decrease physical stock and mark the reservation `COMMITTED`.
- **Release:** restore available stock and mark it `RELEASED`.
- **Failure:** unavailable, locked or insufficient stock is recorded as a failed
  reservation result.
- Expired reservations are released by the auto-release worker only after it
  checks that the linked order is no longer active.

The invariant is `reservedQty = physicalQty - availableQty`; quantities must
remain non-negative.

### Warehouses and stock operations

Merchants create warehouses and update pickup addresses, status and priority.
Pickup address codes are validated through the shipping address-validation port
before persistence. Warehouses must be active to fulfill reservations.

Manual adjustments, safety-stock configuration, batch/expiry tracking, inventory
audits and emergency lock/unlock actions are exposed through inventory services.
Receiving returned goods uses a return-specific restock operation that creates a
missing SKU/warehouse stock row before increasing quantity.

Stock transfers are restricted to two warehouses owned by the same merchant.
`INITIATED` deducts the quantity from the source; `COMPLETED` adds the received
quantity to the destination and records any shortage as damaged stock;
`CANCELLED` restores the source quantity.

## API surface

Routes are under `/api/v1/inventory`:

- `/items`: initialize stock, adjust, audit, lock/unlock, configure safety stock
  and batch/expiry; merchant and admin stock queries/statistics;
- `/reservations`: inspect reservations and system-level commit/release actions;
- `/transfers`: create, complete, cancel and inspect stock transfers;
- `/warehouses`: create, edit pickup address, change status/priority, suspend,
  list and report warehouse stats.

Merchant access is scoped to the merchant/warehouse owner. Emergency stock and
admin-wide operations require the appropriate admin role.

## Data model

The ER diagram shows the declared foreign keys in
`V3.0__init_inventory_schema.sql`. Merchant, SKU and order IDs belong to other
modules and have no cross-module database foreign keys.

```mermaid
erDiagram
    warehouses ||--o{ inventory_items : holds
    warehouses ||--o{ stock_transfers : source
    warehouses ||--o{ stock_transfers : destination

    warehouses {
        varchar warehouse_id PK
        varchar merchant_id
        varchar status
        int priority_level
        varchar province_code
        varchar district_code
        varchar ward_code
    }
    inventory_items {
        varchar sku_id PK
        varchar warehouse_id PK, FK
        int physical_qty
        int available_qty
        int safety_stock_qty
        boolean is_locked
        varchar batch_no
        date expiry_date
    }
    stock_reservations {
        varchar reservation_id PK
        varchar sku_id
        varchar warehouse_id
        varchar order_id
        int qty
        varchar status
        timestamptz expires_at
    }
    stock_transfers {
        varchar transfer_id PK
        varchar merchant_id
        varchar from_warehouse_id FK
        varchar to_warehouse_id FK
        varchar sku_id
        int qty
        varchar status
    }
    stock_adjustments {
        varchar adj_id PK
        varchar sku_id
        varchar warehouse_id
        int qty
        varchar type
        varchar order_id
    }
```

| Table | What it stores and key relationships |
|---|---|
| `warehouses` | Merchant-owned pickup locations, contact/address fields, priority and status. `warehouse_id` is the PK; `merchant_id` has no Catalog FK. |
| `inventory_items` | One stock row per `(sku_id, warehouse_id)`, with physical/available quantities, safety stock, lock, batch and expiry. Composite PK `(sku_id, warehouse_id)`; `warehouse_id` references `warehouses`. A check constraint enforces non-negative quantities and `available_qty <= physical_qty`. |
| `stock_reservations` | Order/SKU/warehouse reservation, quantity, status and expiry/decision times. `reservation_id` is the PK; no FK to order, SKU or warehouse. A partial unique index allows only one active reservation per non-null `(order_id, sku_id, warehouse_id)`. |
| `stock_transfers` | Merchant transfer between two warehouses, SKU, transfer quantity and lifecycle timestamps. `transfer_id` is the PK; both warehouse columns reference `warehouses`; a check constraint forbids the same source and destination. |
| `stock_adjustments` | Inventory adjustment ledger, including adjustment type, reason, order ID and timestamp. `adj_id` is the PK; SKU/warehouse/order IDs have no FKs. |

`reservedQty` is derived as `physicalQty - availableQty`; it is not a stored
column.

## Ports and events

The tables list active cross-module connections in this repository.

### Inbound ports and events

| Caller | Inbound port | Inbound event | Purpose |
|---|---|---|---|
| Ordering | `InventoryStockReservationPort` | — | Reserve, commit and release order stock. |
| Ordering | `InventoryRestockPort` | — | Restock goods after an approved return is received. |
| Ordering | `WarehouseSelectorPort` | — | Select an active warehouse with available stock. |
| Catalog | `InventoryReadinessPort` | — | Find SKUs without an active warehouse stock row before product publish. |
| Recommendation | `StockAvailabilityQueryPort` | — | Filter to SKUs available in at least one warehouse; does not reserve stock. |
| Shipping | `WarehousePickupQueryPort` | — | Read the pickup address for a warehouse. |
| Catalog | — | `MerchantActivatedIntegrationEvent` | Lift warehouse suspensions for the merchant. |
| Catalog | — | `MerchantSuspendedIntegrationEvent` | Suspend the merchant's warehouses. |
| Catalog | — | `MerchantClosedIntegrationEvent` | Suspend the merchant's warehouses. |

### Outbound ports and events

| Destination | Outbound port / publisher | Outbound event | Purpose |
|---|---|---|---|
| Catalog | `MerchantQueryPort` | — | Resolve merchant ownership for stock operations and analytics. |
| Catalog | `MerchantDirectoryQueryPort` | — | Validate/list the merchant owning a warehouse. |
| Catalog | `MerchantOwnershipVerifierPort` | — | Enforce warehouse-owner access in the REST adapter. |
| Ordering | `OrderQueryPort` | — | Keep reservations alive while their order is active during expiry sweeps. |
| Shipping | `WarehouseAddressValidationPort` | — | Validate pickup address codes before warehouse changes are saved. |
| Ordering, Notification | `IntegrationEventPublisher` | `StockCommittedIntegrationEvent` | Ordering and Notification log the stock-commit event. |
| Ordering, Notification | `IntegrationEventPublisher` | `StockReservationFailedIntegrationEvent` | Ordering and Notification log the failed reservation. |
| Catalog | `IntegrationEventPublisher` | `StockReplenishedIntegrationEvent` | Trigger pending back-in-stock alerts for the SKU. |
| Notification | `IntegrationEventPublisher` | `SafetyStockBreachedIntegrationEvent` | Send a low-stock notification to the merchant. |

## Configuration and background work

`modules/inventory/src/main/resources/application-inventory.yml` defines:

| YAML key | Purpose / default |
|---|---|
| `inventory.reservation.default-ttl-seconds` | Default reservation lifetime when the caller omits a TTL: 900 seconds. |
| `inventory.reservation.auto-release.enabled` | Enable the expiry worker; default `true`. |
| `inventory.reservation.auto-release.delay-ms` | Fixed delay between sweeps; default 30,000 ms. |
| `inventory.reservation.auto-release.batch-size` | Maximum expired reservations examined per sweep; default 100. |

The auto-release worker checks `OrderQueryPort` before releasing an expired
reservation. It keeps reservations for orders in `PENDING`, `APPROVED`,
`PREPARING` or `SHIPPED`.

## Tests

Tests live under `modules/inventory/src/test`. Coverage is concentrated in these
areas:

| Area | Representative tests | What is covered |
|---|---|---|
| Inventory items and stock operations | `InventoryItemServiceTest`, `InventoryItemTest`, `InventoryItemPersistenceAdapterTest` | Owner/merchant resolution, initialize/duplicate/already-initialized cases, manual adjustments, safety-stock breach events, batch/expiry tracking, audit reconciliation, lock/unlock, event publication and correction of stock levels. |
| Reservations | `StockReservationServiceTest`, `StockReservationTest`, `StockReservationPersistenceAdapterTest`, `InventoryStockReservationAdapterTest`, `ReservationAutoReleaseSchedulerTest`, `ReservationAutoReleaseWorkerTest`, `SpringInventoryReservationPolicyTest` | Locked stock checks, insufficient/locked/inactive warehouse failure rows, default TTL, same-order idempotency, commit/release idempotency, adjustment records, auto-release ordering/failure isolation and policy binding. |
| Transfers | `StockTransferServiceTest`, `StockTransferTest`, `StockTransferPersistenceAdapterTest` | Different-merchant rejection, source stock deduction, missing destination stock creation, partial receipt/shortage handling, cancellation refund and persistence mapping. |
| Warehouses | `WarehouseServiceTest`, `WarehouseTest`, `WarehousePersistenceAdapterTest`, `WarehouseControllerWebTest`, `WarehouseControllerBranchWebTest` | Merchant ownership, pickup address validation (including unknown codes and foreign warehouses), status/priority/suspension transitions, listing/statistics and REST validation. |
| Selection and contracts | `InventoryWarehouseSelectorAdapterTest`, `InventoryStockReservationAdapterTest`, `InventoryAnalyticsServiceTest`, `InventoryIntegrationEventPublisherTest` | Active/high-priority warehouse selection, cross-module adapter mapping, analytics summaries and integration event construction (committed, failed, replenished, safety stock). |
| REST controllers | `InventoryItemControllerWebTest`, `StockReservationControllerWebTest`, `StockTransferControllerWebTest`, `WarehouseControllerWebTest` | Request validation, authenticated principal plumbing, response envelopes and not-found/forbidden mapping. |
