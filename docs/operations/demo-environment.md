# Demo Environment

This page contains the public demo links, test accounts and safe reset steps.
Use seeded accounts and data only in the demo environment;
never apply demo seed data to production.

## Endpoints

| Purpose | URL |
|---|---|
| Storefront | https://tuantranpro.id.vn |
| Storefront (`www`) | https://www.tuantranpro.id.vn (308 to apex) |
| Backend API | https://api.tuantranpro.id.vn |
| UCP discovery | https://api.tuantranpro.id.vn/.well-known/ucp |
| UCP catalog | https://api.tuantranpro.id.vn/ucp/v1/catalog/search |

## Demo accounts

Password for every seeded account: `P@sswd123.`

| Role | Login |
|---|---|
| System admin | `sys_admin_01@example.test` – `sys_admin_05@example.test` |
| Customer service admin | `cs_admin_01@example.test` – `cs_admin_05@example.test` |
| Buyer | `buyer_001@example.test` – `buyer_100@example.test` |
| Merchant | `merchant_001@example.test` – `merchant_050@example.test` |

## Reset Demo Data

Resetting restores the baseline into a temporary RDS instance, points the existing
backend at it, and restarts the backend. It does not replace the backend
instance.

### 1. Restore the baseline

```powershell
cd infra/terraform
.\scripts\restore-demo-baseline.ps1 -SnapshotId aionn-demo-baseline-20261212-1644
```

The script waits for the restored instance and prints its identifier and endpoint:

```text
Restored instance : aionn-demo-reset-202612122350
Endpoint          : aionn-demo-reset-202612122350.xxxxx.ap-southeast-1.rds.amazonaws.com
```

The values above are examples. Use the actual instance identifier and endpoint
printed by the script in the following steps.

### 2. Switch the demo to the restored database

In AWS Secrets Manager, open `aionn-staging/backend/runtime`, edit its JSON, and
change **only** `POSTGRES_HOST` to the endpoint printed in step 1. Save a new
secret version.

Do not run Terraform to change the database host. Change only `POSTGRES_HOST`;
leave the other secret values unchanged.

### 3. Restart and verify

```powershell
$env:AWS_PROFILE = "aionn"
$instanceId = aws ssm get-parameter --name /aionn-staging/backend-instance-id `
  --region ap-southeast-1 --query Parameter.Value --output text

$commandId = aws ssm send-command --instance-ids $instanceId `
  --document-name AWS-RunShellScript `
  --parameters 'commands=["systemctl restart aionn-backend"]' `
  --region ap-southeast-1 --query Command.CommandId --output text

aws ssm wait command-executed --command-id $commandId --instance-id $instanceId --region ap-southeast-1
```

Wait for readiness:

```powershell
curl.exe -sS -o NUL -w "%{http_code}`n" https://api.tuantranpro.id.vn/actuator/health/readiness
```

Expect HTTP `200`, then sign in with `buyer_001@example.test` to confirm the
demo is available.

On first startup against the restored snapshot, Flyway applies migrations that
are newer than the baseline. Verify the backend log through SSM:

```powershell
$commandId = aws ssm send-command --instance-ids $instanceId `
  --document-name AWS-RunShellScript `
  --parameters 'commands=["journalctl -u aionn-backend --no-pager -n 400 | grep -i flyway | tail -20"]' `
  --region ap-southeast-1 --query Command.CommandId --output text

aws ssm wait command-executed --command-id $commandId --instance-id $instanceId --region ap-southeast-1
aws ssm get-command-invocation --command-id $commandId --instance-id $instanceId `
  --region ap-southeast-1 --query StandardOutputContent --output text
```

Confirm Flyway reports successful completion through `v900.11.0` or a newer
demo migration.

### 4. Undo after the demo

Keep the backend on the restored database for the demo. After the demo, change
only `POSTGRES_HOST` back to
`aionn-staging-postgres.c1me20uwm5bk.ap-southeast-1.rds.amazonaws.com`, save a
new secret version, and restart the backend as in step 3. Verify readiness before
deleting the temporary database. Replace the example ID with the actual restored
instance identifier printed in step 1:

```powershell
$resetDbInstanceId = "aionn-demo-reset-YYYYMMDDHHMM"
aws rds delete-db-instance --db-instance-identifier $resetDbInstanceId `
  --skip-final-snapshot --region ap-southeast-1 --profile aionn
```

## Update the baseline

Only create a baseline after confirming that `POSTGRES_HOST` points to the
database containing the demo data you want to preserve. Set the RDS instance
identifier to match that active database:

```powershell
$env:AWS_PROFILE = "aionn"
$dbInstanceId = "aionn-staging-postgres" # Or the active temporary demo DB identifier.
$name = "aionn-demo-baseline-" + (Get-Date).ToUniversalTime().ToString("yyyyMMdd-HHmm")
aws rds create-db-snapshot --db-instance-identifier $dbInstanceId `
  --db-snapshot-identifier $name --region ap-southeast-1
```
