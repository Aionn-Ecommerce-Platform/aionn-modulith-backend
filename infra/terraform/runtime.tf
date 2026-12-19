resource "aws_ecr_repository" "backend" {
  name                 = "aionn/backend"
  image_tag_mutability = "IMMUTABLE"

  image_scanning_configuration {
    scan_on_push = true
  }

  encryption_configuration {
    encryption_type = "AES256"
  }
}

resource "aws_ecr_lifecycle_policy" "backend" {
  repository = aws_ecr_repository.backend.name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "Retain the latest 10 backend images"
      selection = {
        tagStatus   = "any"
        countType   = "imageCountMoreThan"
        countNumber = 10
      }
      action = { type = "expire" }
    }]
  })
}

resource "aws_cloudwatch_log_group" "application" {
  name              = "/ec2/${local.name}/backend"
  retention_in_days = var.log_retention_days
}

data "aws_ami" "amazon_linux" {
  most_recent = true
  owners      = ["amazon"]

  filter {
    name   = "name"
    values = ["al2023-ami-2023.*-x86_64"]
  }

  filter {
    name   = "virtualization-type"
    values = ["hvm"]
  }
}

resource "aws_lb" "application" {
  name                       = "${local.name}-alb"
  internal                   = false
  load_balancer_type         = "application"
  security_groups            = [aws_security_group.alb.id]
  subnets                    = aws_subnet.public[*].id
  drop_invalid_header_fields = true
}

resource "aws_lb_target_group" "application" {
  name        = "${local.name}-backend"
  port        = 8080
  protocol    = "HTTP"
  target_type = "instance"
  vpc_id      = aws_vpc.main.id

  health_check {
    enabled             = true
    path                = "/actuator/health/readiness"
    healthy_threshold   = 2
    unhealthy_threshold = 3
    interval            = 30
    timeout             = 5
    matcher             = "200"
  }

  deregistration_delay = 30
}

resource "aws_lb_listener" "http_forward" {
  count             = var.certificate_arn == null ? 1 : 0
  load_balancer_arn = aws_lb.application.arn
  port              = 80
  protocol          = "HTTP"

  default_action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.application.arn
  }
}

resource "aws_lb_listener" "http_redirect" {
  count             = var.certificate_arn == null ? 0 : 1
  load_balancer_arn = aws_lb.application.arn
  port              = 80
  protocol          = "HTTP"

  default_action {
    type = "redirect"

    redirect {
      port        = "443"
      protocol    = "HTTPS"
      status_code = "HTTP_301"
    }
  }
}

resource "aws_lb_listener" "https" {
  count             = var.certificate_arn == null ? 0 : 1
  load_balancer_arn = aws_lb.application.arn
  port              = 443
  protocol          = "HTTPS"
  ssl_policy        = "ELBSecurityPolicy-TLS13-1-2-2021-06"
  certificate_arn   = var.certificate_arn

  default_action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.application.arn
  }
}

resource "aws_instance" "application" {
  ami                         = data.aws_ami.amazon_linux.id
  instance_type               = var.ec2_instance_type
  subnet_id                   = aws_subnet.public[0].id
  private_ip                  = local.backend_private_ip
  vpc_security_group_ids      = [aws_security_group.application.id]
  associate_public_ip_address = true
  iam_instance_profile        = aws_iam_instance_profile.application.name
  user_data_replace_on_change = true

  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 2
  }

  root_block_device {
    volume_type           = "gp3"
    volume_size           = var.ec2_root_volume_size
    encrypted             = true
    delete_on_termination = true
  }

  user_data = templatefile("${path.module}/templates/ec2-user-data.sh.tftpl", {
    aws_region             = var.aws_region
    image_parameter        = aws_ssm_parameter.backend_image.name
    runtime_secret         = aws_secretsmanager_secret.runtime.arn
    log_group              = aws_cloudwatch_log_group.application.name
    environment_lines      = join("\n", [for name, value in local.runtime_environment : "${name}=${value}"])
    monitoring_root_url    = var.monitoring_root_url
    monitoring_alert_email = var.monitoring_alert_email
    monitoring_bucket      = aws_s3_bucket.config.bucket
    monitoring_prefix      = "monitoring"
    opensearch_health_url  = "http://${local.opensearch_private_ip}:9200/_cluster/health?wait_for_status=yellow&timeout=2s"
    opensearch_instance_id = aws_instance.opensearch.id
    monitoring_config_hash = sha256(join("\n", [
      local.monitoring_prometheus_config,
      file("${path.module}/../../deploy/monitoring/alerts.yml"),
      file("${path.module}/../../deploy/monitoring/grafana/provisioning/datasources/prometheus.yml"),
      local.monitoring_cloudwatch_datasource,
      file("${path.module}/../../deploy/monitoring/grafana/provisioning/dashboards/dashboards.yml"),
      file("${path.module}/../../deploy/monitoring/grafana/provisioning/alerting/alerting.yml"),
      file("${path.module}/../../deploy/monitoring/grafana/dashboards/aionn-backend.json"),
      file("${path.module}/../../deploy/monitoring/grafana/dashboards/aionn-ucp.json")
    ]))
  })

  depends_on = [
    aws_ecr_repository.backend,
    aws_instance.opensearch,
    aws_iam_role_policy.application,
    aws_ssm_parameter.backend_image,
    aws_secretsmanager_secret_version.runtime,
    aws_s3_object.monitoring_prometheus,
    aws_s3_object.monitoring_alerts,
    aws_s3_object.monitoring_datasource,
    aws_s3_object.monitoring_cloudwatch_datasource,
    aws_s3_object.monitoring_dashboard_provider,
    aws_s3_object.monitoring_alerting,
    aws_s3_object.monitoring_dashboard,
    aws_s3_object.monitoring_dashboard_ucp
  ]

  tags = { Name = "${local.name}-backend" }
}

resource "aws_lb_target_group_attachment" "application" {
  target_group_arn = aws_lb_target_group.application.arn
  target_id        = aws_instance.application.id
  port             = 8080
}