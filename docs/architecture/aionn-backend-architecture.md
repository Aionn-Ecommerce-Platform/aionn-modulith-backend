# Aionn Backend Architecture

This document describes the `aionn-modulith-backend` repository: its module
boundaries, runtime model, data stores, AWS infrastructure and delivery
pipeline. The Next.js storefront lives in `aionn-frontend`; the standalone UCP
adapter lives in `aionn-ucp` and is documented in its own repository.

---

## 1. Overview

The Aionn backend is a **Java 21 / Spring Boot 4.1.2 modular monolith**, built
with Gradle and run as a single application process. It contains ten business
modules and a dedicated internal UCP API module. Together, the business modules
own the platform's commerce operations; their responsibilities are listed in
Section 3. The UCP adapter is a separate service and integrates through the
backend's `/internal/ucp/**` API.

### Technology baseline

| Concern | Choice |
|---|---|
| Runtime | Java 21, Spring Boot 4.1.2, Spring Cloud 2025.1.2 |
| Build | Gradle multi-module, shared BOM |
| Persistence | PostgreSQL 16, Spring Data JPA, Flyway |
| Cache/coordination | Redis 7 (rate limits, idempotency, sessions, OTP, caches) |
| Search | OpenSearch 2.18 optional; in-process adapter in the cloud demo |
| API docs | Springdoc OpenAPI (disabled in the `prod` profile) |
| Observability | Actuator health/metrics, Prometheus endpoint, CloudWatch logs |

---

## 2. System context

```mermaid
flowchart TB
    subgraph Clients[Clients]
        direction LR
        FE[Next.js frontend<br/>buyer, merchant, admin]
        UCP[Standalone UCP adapter]
        Jobs[In-process schedulers<br/>outbox, retries, reports]
    end

    subgraph Backend[Aionn backend]
        API[REST API<br/>/api/v1 + /internal/ucp]
        Modules[Business modules]
        DB[(PostgreSQL<br/>aionn)]
        Redis[(Redis)]

        API --> Modules
        Modules --> DB
        Modules --> Redis
    end

    subgraph Providers[External providers]
        direction LR
        Stripe[Stripe]
        VNPay[VNPay]
        GHN[GHN]
        SMTP[SMTP]
        Cloudinary[Cloudinary]
        Shufti[Shufti KYC]
        Google[Google OAuth / reCAPTCHA]
    end

    FE -->|/api/v1| API
    UCP -->|/internal/ucp/**| API
    Jobs --> Modules
    Modules --> Providers
```

### 2.1 API surface

- REST endpoints are versioned under `/api/v1`; the internal UCP API lives under
  `/internal/ucp`.
- Responses use the shared envelope (`statusCode`, `message`, `data`,
  `timestamp`), with paging metadata for list endpoints.
- Request DTOs are validated with Jakarta Validation; domain and validation errors
  are mapped to stable error codes by each module's exception handler.
- Replay protection applies to selected mutations: order placement
  (`POST /api/v1/ordering/orders`, `/api/v1/ordering/orders/group`) and admin
  refunds require an `Idempotency-Key` header, while payment initiation accepts
  `idempotencyKey` in the body. Identity registration, KYC, security, social-link,
  account deletion/export actions and voucher claims also use the shared
  `@IdempotentRequest` replay cache.
- OpenAPI is enabled locally and disabled in the `prod` profile to avoid exposing
  the internal surface.

---

## 3. Module structure

### 3.1 Backend modules

The backend contains ten commerce modules and one internal integration module:

| Module | Responsibility |
|---|---|
| `identity` | Accounts, login, JWT/session cookies, RBAC, addresses, consent, KYC, MFA, social login |
| `catalog` | Products, variants, categories, brands, merchants, search indexing |
| `inventory` | Stock rows, reservations, adjustments, warehouses, low-stock rules |
| `ordering` | Cart, checkout placement, order state machine, returns, compensation |
| `payment` | Payment methods, PaymentIntents, webhooks, refunds, payouts, ledger |
| `shipping` | Carrier quotes, labels, pickup, tracking, delivery webhooks |
| `promotion` | Vouchers, flash sales, discount rules, campaign eligibility |
| `notification` | Email/SMS/push/in-app delivery, templates, retries, channel policy |
| `recommendation` | Similar items, personalised slates, scheduled model refresh |
| `chat` | Support conversations, messages, WebSocket sessions, auto-reply |
| `ucp-commerce-api` | Internal `/internal/ucp/**` API used by the standalone UCP adapter |

The internal UCP API covers catalog search/lookup, pricing, carts, checkout
quote, headless order placement, Stripe token payment initiation
(`POST /internal/ucp/payments/initiate`), payment sync
(`POST /internal/ucp/payments/{paymentId}/sync`), order snapshots, address
resolution, agent authentication and role checks. It is protected by
`X-Internal-Token` and is never exposed as a browser API. The payment
initiation path accepts an opaque Stripe PaymentMethod token from the
authenticated UCP adapter plus an optional return URL, confirms the
PaymentIntent through the existing payment provider client, supports 3DS
challenge reconciliation through the sync path, and lets the `PaymentCaptured`
event approve the pending order.

### 3.2 Shared modules and application composition

| Module | Responsibility |
|---|---|
| `shared:kernel` | Domain primitives, ULID generation, `Money`, outbox contracts, shared exceptions |
| `shared:contracts` | Cross-module integration events and synchronous ports |
| `shared:infrastructure` | Web filters, security, outbox/inbox, Redis cache, shared provider plumbing |
| `shared:bom` | Published dependency BOM for backend and UCP |
| `app` | Spring Boot startup, profile imports, security wiring, actuator |

### 3.3 Composition and configuration

`app` is the composition root. It imports the base `application.yml` and the
module-specific `application-<module>.yml` files.

- Runtime configuration is supplied through environment variables and the
  runtime secret. `application-prod.yml` disables Swagger, enables health probes
  and configures ECS-formatted logs.
- Each module registers its related settings as type-safe
  `@ConfigurationProperties`.
- `AdminBootstrapInitializer` creates the first `SYSTEM_ADMIN` on production
  startup from `bootstrap.admin.*`; it does nothing when the credentials are
  absent.
- Flyway runs at application startup when `FLYWAY_ENABLED=true` (unset defaults
  to `false`; the local env template sets it to `true`). Demo seed migrations
  are in a separate location and are enabled only for the demo environment.

### 3.4 Module map

```mermaid
flowchart TB
    App[app<br/>startup, security, actuator]

    subgraph Business[Business modules]
        Identity[identity]
        Catalog[catalog]
        Inventory[inventory]
        Ordering[ordering]
        Payment[payment]
        Shipping[shipping]
        Promotion[promotion]
        Notification[notification]
        Recommendation[recommendation]
        Chat[chat]
        UcpApi[ucp-commerce-api]
    end

    subgraph Shared[shared]
        Kernel[kernel]
        Contracts[contracts]
        Infrastructure[infrastructure]
    end

    App --> Business
    Business --> Kernel
    Business --> Contracts
    Business --> Infrastructure
    UcpApi -->|internal UCP contract| Contracts
```

### 3.5 Canonical package layout

```text
com.aionn.<module>/
  domain/
    model/          aggregates and entities
    valueobject/    immutable values
    event/          domain events
    exception/      domain errors
  application/
    service/        orchestration and business flows
    usecase/        thin input-port implementations
    policy/         pure rules and policy interfaces
    port/in/        primary-adapter contracts
    port/out/       persistence/provider contracts
    dto/            application data
    mapper/         domain-to-result mapping
  adapter/
    rest/           controllers, HTTP DTOs, exception handlers
  infrastructure/
    config/         @ConfigurationProperties and Spring wiring
    persistence/    JPA entities, repositories, adapters
    integration/    in-process adapters to other modules
    provider/       payment, KYC, media clients
    carrier/        shipping carriers
    scheduling/     @Scheduled jobs and ShedLock
```

Create a package only when it has a real responsibility. External providers may
use explicit packages such as `infrastructure/provider`, `infrastructure/carrier`,
`infrastructure/search` or `infrastructure/media`.

---

## 4. Layers and dependency rule

```mermaid
flowchart LR
    A[adapter] --> B[application]
    I[infrastructure] --> B
    B --> D[domain]
    A --> D
    I --> D
    APP[app composition root] --> A
    APP --> I
```

- **Domain:** aggregates, entities, value objects, invariants, domain events and
  domain exceptions. No Spring, HTTP, JSON, JPA or provider SDKs.
- **Application:** services, use cases, input/output ports, policies and DTOs.
  Depends only on domain types, ports, policies and `shared/contracts`.
- **Adapter:** controllers inject input/query ports, never application services.
  HTTP DTOs do not double as application or domain models.
- **Infrastructure:** JPA entities/repositories, persistence adapters, provider
  clients, security implementations, schedulers and Spring configuration.

Architecture tests enforce the direction. A module must not import another
business module's classes, including its persistence layer.

---

## 5. Cross-module communication

```mermaid
flowchart LR
    subgraph Ordering[ordering]
        SvcA[Application service]
        Outbox[(Outbox)]
    end
    subgraph Payment[payment]
        Listener[Integration listener]
        SvcB[Application service]
    end
    SvcA -->|port in shared/contracts| SvcB
    SvcA --> Outbox -->|dispatcher| Listener
```

- **Synchronous:** interfaces in `shared/contracts`, implemented by the owning
  module's infrastructure adapter.
- **Asynchronous:** integration events with a stable `eventId` and ordering key.
  The outbox dispatcher publishes them; the inbox aspect de-duplicates delivery.
- **Listener types matter:** a listener consuming another module's event declares
  the integration event type, not the domain type. That is what gives the inbox a
  stable `eventId` to record, so redelivery stays idempotent.
- **Bean names:** adapters implementing shared ports need globally unique Spring
  bean names; use a distinctive class name or an explicit component name.
- **No shared private models:** do not move a module's domain model into the
  shared kernel to bypass the dependency rule.
- **Order scope:** an order belongs to exactly one merchant. Single-order
  placement rejects a cart or agent checkout spanning merchants before any
  reservation, payment or voucher side effect.
  `POST /api/v1/ordering/orders/group` accepts a mixed-merchant cart, splits
  lines by merchant and creates one sub-order per merchant for group payment.

---

## 6. Transactions and external I/O

Database-only writes define the transaction boundary at the application service.
Reads may use read-only transactions. Never perform HTTP, payment, carrier,
SMS/email, captcha, KYC, media or search-engine calls while a database
transaction is open.

```text
1. Read an immutable snapshot in a short transaction.
2. End the transaction and call the external provider.
3. Persist the outcome in a new short transaction.
```

Use a non-transactional orchestrator or a `NOT_SUPPORTED` method with explicit
`TransactionTemplate` phases. Never call a transactional method on the same class
through `this`: self-invocation bypasses the Spring proxy.

---

## 7. Runtime flows

### 7.1 Checkout and payment

```mermaid
sequenceDiagram
    autonumber
    actor Buyer
    participant FE as Next.js frontend
    participant API as Backend API
    participant Ordering
    participant Inventory
    participant Payment
    participant Stripe

    Buyer->>FE: Checkout
    FE->>API: POST /api/v1/ordering/orders (Idempotency-Key)
    API->>Ordering: placeFromLines
    Ordering->>Inventory: reserve stock
    Inventory-->>Ordering: reservation ids
    Ordering->>Ordering: persist PENDING order + outbox event
    Ordering-->>API: PENDING order
    API-->>FE: OrderResponse (orderId)
    FE->>API: POST /api/v1/payments (orderId, gateway, idempotencyKey)
    API->>Payment: initiate
    Payment-->>API: PaymentResponse (paymentId, clientSecret)
    API-->>FE: paymentId + clientSecret
    FE->>Stripe: confirmCardPayment(clientSecret)
    Stripe-->>FE: 3DS result
    FE->>API: POST /api/v1/payments/{paymentId}/sync
    API->>Payment: sync and reconcile provider status
    Payment-->>API: PAID
    API-->>FE: PaymentResponse (PAID)
    Payment->>Ordering: PaymentCaptured event via outbox
    Ordering->>Ordering: approve order + publish approved event
```

The backend never receives raw card data. Stripe returns `clientSecret` in
`PaymentResponse`; VNPay returns `redirectUrl` and confirms through its
return/IPN callbacks. COD orders are approved during placement.

### 7.2 Order lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> APPROVED: payment approved
    PENDING --> CANCELLED: payment failed / timeout
    APPROVED --> PREPARING: merchant confirms
    PREPARING --> SHIPPED: carrier picked up
    SHIPPED --> COMPLETED: all shipments delivered / system admin completes
    APPROVED --> REJECTED: merchant rejects
    PREPARING --> CANCELLED: carrier return
    SHIPPED --> CANCELLED: carrier return
    COMPLETED --> [*]
    CANCELLED --> [*]
    REJECTED --> [*]
```

Returns use a separate `OrderReturn` aggregate. `ReturnStatus` follows
`REQUESTED -> APPROVED -> ITEM_RECEIVED`, with `REJECTED` and `CANCELLED`
branches; `ITEM_RECEIVED` is terminal. `OrderReturn` tracks refund progress
separately as `ReturnRefundStatus` (`NOT_REQUIRED`, `PENDING`, `REFUNDED`,
`FAILED`), starting after goods are received. Carrier returns cancel the order as
`RETURNED_TO_SENDER` and refund the goods amount (COD orders skip refund).

---

## 8. Data architecture

| Store | Contents | Notes |
|---|---|---|
| PostgreSQL `aionn` | Every module's tables | Single RDS instance, module-owned tables, Flyway migrations |
| Redis | Rate limits, idempotency, sessions, OTP challenges, caches | Backend uses database index `0`; TLS in transit |
| OpenSearch | Optional catalog search index | Local Compose provides 2.18; cloud demo uses `CATALOG_SEARCH_PROVIDER=in-process` |
| Cloudinary | Product, avatar and KYC media | Backend stores URLs, not binaries |
| S3 | Terraform `tfvars` snapshots | Versioned, AES256, public access blocked |

### Reliability primitives

- **Transactional outbox + inbox:** the mutation and its event commit together;
  delivery is at least once and consumers are idempotent.
- **Compensation tasks:** failed provider calls (refunds, stock commits,
  reservation releases, shipment registration) are persisted and retried with
  backoff. Amount-bearing refund tasks use `AMOUNT_PENDING`/`AMOUNT_FAILED` so a
  rollback worker cannot replay the wrong amount.
- **ShedLock:** singleton scheduled jobs use database locks. The outbox
  dispatcher instead uses row leases and `FOR UPDATE SKIP LOCKED`.
- **Flyway:** immutable migrations per module. Demo seeds live under `db-demo`
  and load only when the demo Flyway location is enabled.

### 8.1 Background processing

Scheduled jobs live under each module's `infrastructure/scheduling` and use
ShedLock when only one instance may run them:

- outbox dispatch and shipment status polling;
- compensation retry, return refund retry and shipment registration
  reconciliation;
- order auto-cancel and reservation auto-release;
- notification retry;
- session cleanup, account deletion, data export and legacy KYC cleanup;
- voucher/campaign release, auto-payout, settlement reconciliation;
- recommendation model refresh, popularity and interaction pruning.

Per-item jobs separate the scheduler from a worker so each item passes through a
Spring proxy and gets its own transaction. The outbox dispatcher is the exception:
it coordinates workers with row leases and `FOR UPDATE SKIP LOCKED` instead of a
singleton lock.

---

## 9. Integration providers

| Integration | Purpose |
|---|---|
| Stripe | Card PaymentIntents, 3DS challenge, refunds, webhooks |
| VNPay | Sandbox bank-transfer payments and return URL |
| GHN | Address resolution, quotes, shipment registration, labels, tracking webhooks |
| SMTP | Registration, order and return emails |
| Cloudinary | Product, avatar and KYC images |
| Shufti | Seller/buyer KYC verification |
| Google OAuth | Social login |
| Google reCAPTCHA | Registration abuse protection |

Provider credentials live in Secrets Manager. The cloud demo uses sandbox/test
values; no production money or real carrier bookings are performed.

---

## 10. AWS infrastructure

Region: `ap-southeast-1` (Singapore). The Terraform environment is named
`staging` even though it serves the public demo; renaming resources would
recreate the VPC, RDS and EC2.

### 10.1 Deployment topology

```mermaid
flowchart TB
    Browser[Browser / API client] --> Api[api.tuantranpro.id.vn]

    subgraph AWS[AWS VPC 10.20.0.0/16]
        subgraph Public[Public subnets - 2 AZ]
            ALB[Application Load Balancer<br/>TLS 1.3 + ACM]
            BE[EC2 backend<br/>t3.small, Docker]
        end
        subgraph Private[Private subnets - 2 AZ]
            RDS[(RDS PostgreSQL 16<br/>aionn)]
            Redis[(ElastiCache Redis 7)]
        end
    end

    subgraph Platform[AWS platform services]
        ECR[ECR aionn/backend]
        Secrets[Secrets Manager]
        SSM[SSM parameters + Session Manager]
        Logs[CloudWatch logs and alarms]
        SNS[SNS alarm email]
        S3[S3 config bucket]
    end

    Api --> ALB
    ALB --> BE
    BE --> RDS
    BE --> Redis
    ECR --> BE
    Secrets --> BE
    SSM --> BE
    BE --> Logs
    Logs --> SNS
    S3 -. tfvars snapshots .-> SSM
```

The ALB also routes `/ucp`, `/.well-known/ucp` and `/internal/ucp/events` to the
separate UCP service. That target group and instance are documented in the UCP
repository.

### 10.2 Network

- VPC `10.20.0.0/16`, two public and two private subnets across two AZs.
- Public subnets: internet-facing ALB and the backend EC2 host.
- Private subnets: RDS PostgreSQL and ElastiCache Redis, no public access.
- Security groups:
  - ALB accepts `80/443` from the internet.
  - Backend accepts `8080` only from the ALB security group.
  - PostgreSQL accepts `5432` only from the application security groups.
  - Redis accepts `6379` only from the application security groups.
- Outbound provider calls use the Internet Gateway. There is no SSH port; the
  instance is administered through SSM Session Manager.

### 10.3 Compute and data

| Resource | Configuration |
|---|---|
| Backend EC2 | `t3.small`, 20 GiB gp3, Amazon Linux 2023, Docker, read-only container root with writable `/tmp` |
| RDS | PostgreSQL 16, `db.t4g.micro`, 20 GiB gp3, encrypted, Single-AZ, 7-day backups |
| Redis | `cache.t4g.micro`, one node, TLS + at-rest encryption + auth token |
| ECR | Immutable tags, lifecycle policy, repository `aionn/backend` |
| ALB | HTTPS listener with `ELBSecurityPolicy-TLS13-1-2-2021-06`; HTTP redirects to HTTPS |
| Target health | `/actuator/health/readiness` |

The same RDS instance also hosts the UCP database (`aionn_ucp`); the backend uses
only `aionn`. Redis is shared, with the backend on database index `0` and UCP on
index `1`.

### 10.4 Release configuration

- `/aionn-staging/backend-image` holds the image the next restart will run.
- `/aionn-staging/backend-instance-id` lets the deploy workflow find the host.
- The runtime secret `aionn-staging/backend/runtime` is a JSON document read by
  EC2 user data at boot; no secret is baked into the image.
- `aionn-staging-config-<account-id>` stores versioned `staging.tfvars`
  snapshots with AES256 encryption and public access blocked.
- GitHub Actions assumes AWS roles through GitHub OIDC; no long-lived AWS keys
  live in the repository.

### 10.5 Observability

- Actuator exposes `health`, `info`, `metrics` and `prometheus`.
- `/actuator/prometheus` and `/actuator/metrics` require `X-Metrics-Token`
  (`metrics.scrape-token`, backed by `METRICS_SCRAPE_TOKEN`).
- Docker `awslogs` ships container logs to CloudWatch with 30-day retention.
- Alarms: unhealthy ALB targets, EC2 CPU above 80%, RDS free storage below
  5 GiB. Alarm actions publish to SNS; email subscription is optional.
- `deploy/monitoring` provides Prometheus alerts and provisioned Grafana
  dashboards for the backend (HTTP health, order/payment lifecycle rates,
  payment timeout outcomes, provider failures, outbox/compensation dead letters)
  and the UCP adapter (scrape health, request rates/latency, webhook outcomes,
  JVM heap), plus Resilience4j circuit-breaker and retry panels. Terraform starts
  Prometheus/Grafana on the backend EC2 instance in production and exposes
  Grafana through the ALB at `/grafana/`; dashboards and alert definitions remain
  in the repository and are published to the private config bucket for
  user-data to copy at boot. Grafana also provisions a read-only CloudWatch Logs
  datasource for backend/UCP log exploration. Prometheus scrapes the UCP adapter
  over the private VPC at `/actuator/prometheus` using the shared
  `X-Metrics-Token`. The outbox and compensation tables expose retry state for
  operators.

## 11. Security

- **Authentication:** JWT access tokens plus rotating refresh sessions; cookies
  are `Secure` with the configured `SameSite` policy; CSRF tokens protect
  state-changing browser calls.
- **Authorization:** role-based access (`BUYER`, `MERCHANT`, `CS_ADMIN`,
  `SYSTEM_ADMIN`) enforced at controllers and policies.
- **Abuse controls:** per-IP/identity rate limits, idempotency keys, registration
  captcha, OTP attempt limits and a metrics scrape token.
- **Internal UCP boundary:** `/internal/ucp/**` requires `X-Internal-Token`
  (`INTERNAL_UCP_TOKEN`), shared with the UCP adapter.
- **Provider trust:** Stripe webhook signatures, GHN webhook secret, signed UCP
  webhooks (in the adapter).
- **Data:** RDS and Redis encrypted and private, Secrets Manager for credentials,
  least-privilege instance roles, SSM Session Manager instead of SSH.
- **Browser edge:** explicit CORS allow-list, HTTPS redirect at the ALB, HSTS and
  security headers.
- **Privacy:** consent gate for terms/privacy, legal document versions, KYC
  verification, data-export requests and account deletion/anonymisation.

---

## 12. Build, test and delivery

```mermaid
flowchart LR
    PR[Pull request] --> Build[Build + unit/integration tests]
    Build --> Sonar[Sonar quality gate]
    Sonar -->|merge main| Image[Docker image<br/>ECR aionn/backend]
    Image --> Param[Update /aionn-staging/backend-image]
    Param --> Restart[SSM restart aionn-backend]
    Restart --> Health[Readiness check]
```

- Pull requests run the Gradle build, tests, Docker image build and Sonar.
- Merging to `main` publishes an immutable SHA-tagged image, updates the SSM
  parameter and restarts the service through SSM. EC2 is not replaced.
- Terraform is not run from `main` for routine deploys. The cloud demo has
  configuration drift (CORS/cookie values in the runtime secret), and a full
  apply would revert it or replace the instance.
- The demo database can be reset from the RDS baseline snapshot without touching
  Terraform: restore the snapshot, patch only `POSTGRES_HOST` in the runtime
  secret, and restart the backend.

### 12.1 Tests and quality gates

- **ArchUnit:** enforces layer direction and prevents cross-module imports.
- **Unit tests:** services, policies and domain behavior.
- **Controller/web tests:** request validation, error envelope, security rules.
- **Integration tests:** Testcontainers PostgreSQL, Flyway migrations, outbox and
  persistence adapters.
- **Sonar:** the pull request quality gate requires 80% coverage on new code and
  clean reliability/security ratings.
- **Docker:** every pull request validates the production image build.

Definition of done for a module or feature: architecture tests pass, no external
I/O inside a transaction, REST exposes DTOs rather than domain models, database
changes have immutable Flyway migrations, configuration is type-safe, important
failure paths are tested, and the module is wired into `app` with a clean
application context.

---

## 13. Environments

| Environment | Purpose | Data |
|---|---|---|
| Local | Development and E2E | Docker Compose: PostgreSQL 16, Redis 7, OpenSearch 2.18 |
| Cloud demo (`staging`) | SIT reviews | Seeded demo data on a restored RDS baseline; GHN sandbox quotes, Stripe test cards, SMTP email, sandbox KYC |
| Production | Not provisioned | Same topology would need Multi-AZ, autoscaling, remote Terraform state and production providers |

Demo-only settings that must stay:

```text
SPRING_FLYWAY_LOCATIONS = classpath:db,classpath:db-demo
ORDERING_AUTO_CANCEL_ENABLED = false
SHIPPING_STATUS_POLLER_ENABLED = false
NOTIFICATION_SMS_ENABLED = false
NOTIFICATION_PUSH_ENABLED = false
```

`ORDERING_AUTO_CANCEL_ENABLED` and `SHIPPING_STATUS_POLLER_ENABLED` are disabled
because seeded orders do not exist in GHN. Shipping quotes still call the real GHN
sandbox. SMS/push are disabled; email is the notification channel.

---
