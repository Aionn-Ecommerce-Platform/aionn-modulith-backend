# Aionn demo environment

Single cloud demo stack used for lecturer/SIT reviews. Terraform still calls it
`staging` because renaming the resources would recreate the VPC, RDS, ALB and EC2.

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
| System admin | `sys_admin_01@example.test` |
| Buyer | `buyer_001@example.test` … `buyer_100@example.test` |
| Seller | `merchant_005@example.test` (Elegance Fashion) |

Seeded data: 10,000 products, 64,245 orders, 50 merchants, 95,245 order items.

## Warehouse pickup addresses

Merchant registration stores only the storefront province. The shipping origin
lives on a warehouse and must carry a street address plus province/district/ward
codes that GHN can resolve. Creating or editing a warehouse now rejects codes
the carrier cannot map, instead of silently falling back to the platform GHN
origin.

Demo-only migration `V900.3.1` backfills the seeded warehouses with a resolvable
HCMC pickup address. A merchant without a valid warehouse sees a setup banner in
the console; the registration success page links straight to the warehouse form.

## Runtime flags that must stay

```text
SPRING_FLYWAY_LOCATIONS = classpath:db,classpath:db-demo
ORDERING_AUTO_CANCEL_ENABLED = false
SHIPPING_STATUS_POLLER_ENABLED = false
NOTIFICATION_SMS_ENABLED = false
NOTIFICATION_PUSH_ENABLED = false
```

`ORDERING_AUTO_CANCEL_ENABLED` and `SHIPPING_STATUS_POLLER_ENABLED` are disabled
because seeded orders and shipments do not exist in GHN. Shipping quotes at
checkout still call the real GHN API.

## Baseline snapshot

Created right after the demo seed finished:

```text
aionn-demo-baseline-20261212-1644
```

List available snapshots with:

```powershell
$env:AWS_PROFILE = "aionn"
aws rds describe-db-snapshots --snapshot-type manual --region ap-southeast-1 `
  --query "DBSnapshots[*].[DBSnapshotIdentifier,Status,SnapshotCreateTime]" --output table
```

## Reset procedure

The backend database host now lives in the runtime secret, so switching to a
restored database only needs a secret update and a restart. EC2 is not replaced.

### 1. Restore the baseline into a temporary instance

```powershell
cd infra/terraform
.\scripts\restore-demo-baseline.ps1 -SnapshotId aionn-demo-baseline-20261212-1644
```

The script prints the new instance id and endpoint, for example:

```text
Restored instance : aionn-demo-reset-202612122350
Endpoint          : aionn-demo-reset-202612122350.xxxxx.ap-southeast-1.rds.amazonaws.com
```

### 2. Point the backend at the restored database

Add the override to `infra/terraform/staging.tfvars`:

```hcl
postgres_host_override = "aionn-demo-reset-202612122350.xxxxx.ap-southeast-1.rds.amazonaws.com"
```

Apply only the secret:

```powershell
$env:AWS_PROFILE = "aionn"
terraform apply -auto-approve -var-file staging.tfvars -target="aws_secretsmanager_secret_version.runtime"
```

### 3. Restart the backend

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

Then wait for readiness (the catalog index rebuild can take a few minutes):

```powershell
curl.exe -sS -o NUL -w "%{http_code}`n" https://api.tuantranpro.id.vn/actuator/health/readiness
```

Expect `200`, then log in with `buyer_001@example.test`.

### 4. Undo after the demo

Remove `postgres_host_override` from `staging.tfvars`, apply the secret and
restart again:

```powershell
terraform apply -auto-approve -var-file staging.tfvars -target="aws_secretsmanager_secret_version.runtime"
# restart aionn-backend as in step 3
```

Delete the temporary instance:

```powershell
aws rds delete-db-instance --db-instance-identifier aionn-demo-reset-202612122350 `
  --skip-final-snapshot --region ap-southeast-1
```

## Refresh the baseline

Only run this while `postgres_host_override` is unset **and** the backend runs on
`aionn-staging-postgres`. If the override is active, snapshot the restored
instance (or undo the override first) — otherwise the snapshot captures the old
database instead of the one the demo wrote to.

If the demo data is updated and you want a newer baseline:

```powershell
$env:AWS_PROFILE = "aionn"
$name = "aionn-demo-baseline-" + (Get-Date).ToUniversalTime().ToString("yyyyMMdd-HHmm")
aws rds create-db-snapshot --db-instance-identifier aionn-staging-postgres `
  --db-snapshot-identifier $name --region ap-southeast-1
```

Manual snapshots count toward RDS backup storage and may incur a storage charge
(a 20 GB snapshot is roughly $2/month). A restored instance also costs the usual
instance and storage price, so delete it when the demo ends.

## Notes

- UCP keeps its own database (`aionn_ucp`) and Redis database index `1`.
  Resetting the commerce database does not reset UCP checkout sessions.
- The backend image is resolved from `/aionn-staging/backend-image`; UCP from
  `/aionn-staging/ucp-image`. Terraform never overwrites those values after the
  first create.
- Deploys: merge to `main` in the backend or UCP repository. Both workflows
  build, push to ECR, update the SSM parameter and restart the service.
- `staging.tfvars` snapshots are versioned in
  `s3://aionn-staging-config-020272288314/terraform/staging/staging.tfvars`.
- Demo đánh dấu đơn đã giao bằng webhook GHN (dùng cho báo cáo):
  [order-delivery-demo.md](order-delivery-demo.md).
