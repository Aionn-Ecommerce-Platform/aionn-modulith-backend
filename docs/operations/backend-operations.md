# Backend Operations

This guide covers operational practices shared by the backend as a whole.
Feature-specific behavior belongs in the relevant module documentation. For
cloud-demo access and database reset instructions, see
[demo-environment.md](demo-environment.md). For test commands and local E2E
setup, see [testing-strategy.md](../conventions/testing-strategy.md).

## Local runtime

Create the local environment files and fill in local credentials before starting
Compose. Copy `.env.example` to `envs/common.env`, or run the Windows initializer
`scripts/dev/init-local-env.ps1`, which also creates module env files and
preserves existing ones. Set a non-blank `POSTGRES_PASSWORD` and the other local
values required by the stack.

Use the repository commands to start and stop the local dependencies and app:

```powershell
make infra-up
make run
make test
make infra-down
```

On Windows without GNU Make:

```powershell
powershell -ExecutionPolicy Bypass -File scripts/dev/init-local-env.ps1
# edit envs/common.env and fill in local credentials
docker compose --env-file envs/common.env -f docker/docker-compose.yml up -d
powershell -ExecutionPolicy Bypass -File scripts/dev/start-local-backend.ps1
```

Spring Boot does not load `envs/*.env` automatically. Direct `bootRun` only sees
variables already exported in the shell. Keep local credentials in ignored
`envs/` files; never commit them.

## Runtime configuration and secrets

- `application.yml` provides defaults and imports module configuration.
- `dev` is for local development; `prod` enables production validation.
- Use type-safe `@ConfigurationProperties` for grouped settings.
- Supply production secrets through the runtime secret manager, not tracked
  configuration files, user data or container images.
- Do not apply Terraform from `main` for routine releases. The cloud demo has
  deliberate runtime-secret values that differ from Terraform inputs; a full
  apply can revert them or replace infrastructure. See
  [demo-environment.md](demo-environment.md) for the safe database-reset path.

## Database and migrations

The backend uses PostgreSQL database `aionn`. Modules own their tables and
migrations; the app starts Flyway against the configured locations.

- `classpath:db` contains production schema migrations and approved reference
  data.
- `classpath:db-demo` contains demo fixtures and must never be enabled against
  production.
- Never edit a migration that has already run in a shared environment. Add a
  new, higher-version migration instead.
- Do not duplicate a migration version under multiple Flyway locations.
- Use `TIMESTAMPTZ` for persisted machine timestamps.
- Do not run `flyway repair` against production without an approved recovery plan.

## Durable events and background work

Database changes that require durable asynchronous work use the transactional
outbox: persist the business state and outbox event in one transaction. The
dispatcher delivers at least once; consumers must be idempotent and record
inbox receipts where applicable.

Operationally:

- Monitor outbox backlog age, retry counts, expired leases, dead letters and
  event compatibility failures. The repository monitoring stack includes
  outbox/compensation dead-letter alerts and a Grafana backend dashboard.
- Preserve diagnostic evidence before replaying or removing dead-letter events.
- Outbox dead letters are listed and requeued through
  `/api/v1/admin/outbox/dead-letters` (`GET`, `POST /{eventId}/requeue`).
  Ordering compensation dead letters are listed and requeued through
  `/api/v1/admin/ordering/compensation/dead-letters` (`GET`,
  `POST /{taskId}/requeue`); both require `ROLE_SYSTEM_ADMIN`. Investigate and
  fix the underlying failure before requeueing so the task does not immediately
  dead-letter again.
- Do not call external providers while a database transaction is open. Persist
  retryable work and perform provider I/O after commit.
- Singleton scheduled jobs use ShedLock with unique lock names and durations
  based on measured runtime. The outbox dispatcher uses row-level locking and
  leases instead of a singleton lock.
- Scheduled work that needs per-item transactions must call a separate worker
  through a Spring proxy; self-invocation bypasses transaction proxies.
- Asynchronous tasks use bounded executors. Event listeners should persist or
  enqueue work, not perform slow provider or search calls on the outbox thread.

## Operational references

- [Demo Environment](demo-environment.md): endpoints, test accounts, baseline
  reset and demo-specific constraints.
- [Shipping](../modules/06-shipping.md): GHN webhook demo and shipment operations.
- [Testing Strategy](../conventions/testing-strategy.md): verification commands,
  test infrastructure and E2E setup.
- [Aionn Backend Architecture](../architecture/aionn-backend-architecture.md):
  runtime topology, AWS deployment and system boundaries.
