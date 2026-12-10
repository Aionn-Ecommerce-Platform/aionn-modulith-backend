# Monitoring

Prometheus + Grafana for the backend (and optionally UCP).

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

## Alerts

`alerts.yml` includes basic alerts:

- backend down
- 5xx rate > 5%
- p95 latency > 1s
- JVM heap > 90%

Add notification channels in Grafana/Alertmanager.
