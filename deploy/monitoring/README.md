# Monitoring

Prometheus + Grafana for the backend (and optionally UCP).

The same dashboards (`aionn-backend` and `aionn-ucp`), alert definitions and
Grafana alerting provisioning are uploaded to the private config S3 bucket by
`infra/terraform`, and the backend EC2 user-data copies them into
`/opt/aionn/monitoring` before starting the containers. Prometheus scrapes the
UCP adapter privately over the VPC using the shared metrics token and exposes
UCP protocol, latency, webhook and JVM panels. Production serves Grafana through the ALB at
`var.monitoring_root_url` (default `https://api.tuantranpro.id.vn/grafana/`).
Grafana SMTP uses the `NOTIFICATION_SMTP_*` credentials from the runtime
secret, and alerts are routed to `var.monitoring_alert_email`. Terraform
outputs `monitoring_url` and the initial `grafana_admin_password`. Apply the
Terraform change once to install or update the monitoring containers.

## Backend requirements

The backend exposes:

- `/actuator/prometheus`
- `/actuator/metrics`
- `/actuator/health`
- `/actuator/health/liveness`
- `/actuator/health/readiness`

Prometheus metrics are protected by `X-Metrics-Token`, configured with
`METRICS_SCRAPE_TOKEN` on the backend.

Swagger is disabled in the `prod` profile.

## UCP requirements

The UCP adapter exposes `/actuator/health`, `/actuator/health/readiness` and
`/actuator/prometheus`. The scrape endpoint requires `X-Metrics-Token` matching
`UCP_METRICS_TOKEN`; Prometheus reaches it over the private VPC on port 8081.
Terraform stores the token in the UCP runtime secret and adds a security-group
ingress rule from the backend instance.

## CloudWatch Logs in Grafana

Grafana is provisioned with a read-only `CloudWatch Logs` datasource
(`cloudwatch-logs`) for the existing `/ec2/aionn-staging/backend` and
`/ec2/aionn-staging/ucp` log groups. Open **Explore**, select the CloudWatch
Logs datasource, and query either log group without adding a log-shipping
container. The backend EC2 role has read-only CloudWatch Logs permissions,
`cloudwatch:ListMetrics` so Grafana's datasource health check reports OK, and
metadata hop limit 2 so the Grafana container can obtain instance-role
credentials.

Applying Terraform changes to the UCP runtime secret does not automatically
restart an existing UCP container because the container reads the secret at
service start. After applying a monitoring change that adds or rotates
`UCP_METRICS_TOKEN`, restart UCP through SSM and verify the scrape target:

```powershell
$instanceId = aws ssm get-parameter --name /aionn-staging/ucp-instance-id `
  --region ap-southeast-1 --query Parameter.Value --output text
$commandId = aws ssm send-command --instance-ids $instanceId `
  --document-name AWS-RunShellScript `
  --parameters 'commands=["systemctl restart aionn-ucp"]' `
  --region ap-southeast-1 --query Command.CommandId --output text
aws ssm wait command-executed --command-id $commandId `
  --instance-id $instanceId --region ap-southeast-1
# Confirm up{job="aionn-ucp"} == 1 in Prometheus or the Aionn UCP dashboard.
```

## Run

```bash
# Replace change-me with the backend METRICS_SCRAPE_TOKEN in prometheus.yml.
docker compose up -d
```

- Prometheus: http://localhost:9090
- Grafana: http://localhost:3001

Set `GRAFANA_ADMIN_PASSWORD` before starting.

Grafana provisions the Prometheus datasource and the **Aionn Backend** dashboard
under the `Aionn` folder. The dashboard covers HTTP health, order/payment
lifecycle rates, auto-cancellations, payment timeout outcomes, provider
failures, and outbox/compensation dead letters.

## Alerts

`alerts.yml` includes:

- backend down
- 5xx rate > 5%
- p95 latency > 1s
- JVM heap > 90%
- Resilience4j circuit breaker open
- outbox dead letters > 0
- compensation dead letters > 0
- payment timeout sweep errors
- payment provider failure rate > 20%
- UCP adapter down
- UCP 5xx rate > 5%
- UCP p95 latency > 1s
- UCP webhook failure rate > 20%

Prometheus evaluates these rules independently from notification delivery. To
send alert emails, connect Prometheus to an Alertmanager (for example Grafana's
built-in Alertmanager) configured with the provisioned `aionn-email` contact
point; notification delivery is optional deployment configuration and is not
enabled by the rules files alone. CloudWatch also provides host-level alarms for
unhealthy ALB targets, EC2 CPU and RDS free storage.
