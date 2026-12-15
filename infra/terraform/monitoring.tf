resource "random_password" "metrics_scrape_token" {
  length  = 48
  special = false
}

resource "random_password" "grafana_admin" {
  length  = 32
  special = false
}

locals {
  monitoring_prometheus_base = replace(
    replace(
      file("${path.module}/../../deploy/monitoring/prometheus.yml"),
      "backend:8080",
      "host.docker.internal:8080"
    ),
    "\"change-me\"",
    jsonencode(local.metrics_scrape_token)
  )
  monitoring_cloudwatch_datasource = replace(
    file("${path.module}/../../deploy/monitoring/grafana/provisioning/datasources/cloudwatch.yml"),
    "defaultRegion: ap-southeast-1",
    "defaultRegion: ${var.aws_region}"
  )
  monitoring_prometheus_config = join("", [
    local.monitoring_prometheus_base,
    "\n  - job_name: aionn-ucp\n",
    "    metrics_path: /actuator/prometheus\n",
    "    static_configs:\n",
    "      - targets: [\"${aws_instance.ucp.private_ip}:8081\"]\n",
    "    http_headers:\n",
    "      X-Metrics-Token:\n",
    "        values: [",
    jsonencode(local.metrics_scrape_token),
    "]\n"
  ])
}

resource "aws_s3_object" "monitoring_prometheus" {
  bucket                 = aws_s3_bucket.config.id
  key                    = "monitoring/prometheus.yml"
  content                = local.monitoring_prometheus_config
  content_type           = "text/yaml; charset=utf-8"
  server_side_encryption = "AES256"
  tags                   = local.common_tags
}

resource "aws_s3_object" "monitoring_alerts" {
  bucket                 = aws_s3_bucket.config.id
  key                    = "monitoring/alerts.yml"
  content                = file("${path.module}/../../deploy/monitoring/alerts.yml")
  content_type           = "text/yaml; charset=utf-8"
  server_side_encryption = "AES256"
  tags                   = local.common_tags
}

resource "aws_s3_object" "monitoring_datasource" {
  bucket                 = aws_s3_bucket.config.id
  key                    = "monitoring/grafana/provisioning/datasources/prometheus.yml"
  content                = file("${path.module}/../../deploy/monitoring/grafana/provisioning/datasources/prometheus.yml")
  content_type           = "text/yaml; charset=utf-8"
  server_side_encryption = "AES256"
  tags                   = local.common_tags
}

resource "aws_s3_object" "monitoring_cloudwatch_datasource" {
  bucket                 = aws_s3_bucket.config.id
  key                    = "monitoring/grafana/provisioning/datasources/cloudwatch.yml"
  content                = local.monitoring_cloudwatch_datasource
  content_type           = "text/yaml; charset=utf-8"
  server_side_encryption = "AES256"
  tags                   = local.common_tags
}

resource "aws_s3_object" "monitoring_dashboard_provider" {
  bucket                 = aws_s3_bucket.config.id
  key                    = "monitoring/grafana/provisioning/dashboards/dashboards.yml"
  content                = file("${path.module}/../../deploy/monitoring/grafana/provisioning/dashboards/dashboards.yml")
  content_type           = "text/yaml; charset=utf-8"
  server_side_encryption = "AES256"
  tags                   = local.common_tags
}

resource "aws_s3_object" "monitoring_alerting" {
  bucket                 = aws_s3_bucket.config.id
  key                    = "monitoring/grafana/provisioning/alerting/alerting.yml"
  content                = file("${path.module}/../../deploy/monitoring/grafana/provisioning/alerting/alerting.yml")
  content_type           = "text/yaml; charset=utf-8"
  server_side_encryption = "AES256"
  tags                   = local.common_tags
}

resource "aws_s3_object" "monitoring_dashboard" {
  bucket                 = aws_s3_bucket.config.id
  key                    = "monitoring/grafana/dashboards/aionn-backend.json"
  content                = file("${path.module}/../../deploy/monitoring/grafana/dashboards/aionn-backend.json")
  content_type           = "application/json; charset=utf-8"
  server_side_encryption = "AES256"
  tags                   = local.common_tags
}

resource "aws_s3_object" "monitoring_dashboard_ucp" {
  bucket                 = aws_s3_bucket.config.id
  key                    = "monitoring/grafana/dashboards/aionn-ucp.json"
  content                = file("${path.module}/../../deploy/monitoring/grafana/dashboards/aionn-ucp.json")
  content_type           = "application/json; charset=utf-8"
  server_side_encryption = "AES256"
  tags                   = local.common_tags
}

resource "aws_lb_target_group" "monitoring" {
  name        = "${local.name}-monitoring"
  port        = 3001
  protocol    = "HTTP"
  target_type = "instance"
  vpc_id      = aws_vpc.main.id

  health_check {
    enabled             = true
    path                = "/grafana/api/health"
    healthy_threshold   = 2
    unhealthy_threshold = 5
    interval            = 30
    timeout             = 5
    matcher             = "200"
  }

  deregistration_delay = 30
}

resource "aws_lb_target_group_attachment" "monitoring" {
  target_group_arn = aws_lb_target_group.monitoring.arn
  target_id        = aws_instance.application.id
  port             = 3001
}

resource "aws_lb_listener_rule" "monitoring" {
  listener_arn = var.certificate_arn == null ? aws_lb_listener.http_forward[0].arn : aws_lb_listener.https[0].arn
  priority     = 20

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.monitoring.arn
  }

  condition {
    path_pattern {
      values = ["/grafana", "/grafana/*"]
    }
  }
}
