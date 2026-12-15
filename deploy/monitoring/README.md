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
- outbox dead letters > 0
- compensation dead letters > 0
- payment timeout sweep errors
- payment provider failure rate > 20%

Add notification channels in Grafana/Alertmanager. CloudWatch also provides
host-level alarms for unhealthy ALB targets, EC2 CPU and RDS free storage.
