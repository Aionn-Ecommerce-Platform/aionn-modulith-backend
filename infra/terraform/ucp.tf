locals {
  # HTTP-only staging has no HTTPS listener; production uses the TLS listener.
  ucp_listener_arn = var.certificate_arn == null ? aws_lb_listener.http_forward[0].arn : aws_lb_listener.https[0].arn
}

resource "aws_ecr_repository" "ucp" {
  name                 = "aionn/ucp"
  image_tag_mutability = "IMMUTABLE"

  image_scanning_configuration {
    scan_on_push = true
  }

  encryption_configuration {
    encryption_type = "AES256"
  }
}

resource "aws_ecr_lifecycle_policy" "ucp" {
  repository = aws_ecr_repository.ucp.name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "Retain the latest 10 UCP images"
      selection = {
        tagStatus   = "any"
        countType   = "imageCountMoreThan"
        countNumber = 10
      }
      action = { type = "expire" }
    }]
  })
}

resource "aws_cloudwatch_log_group" "ucp" {
  name              = "/ec2/${local.name}/ucp"
  retention_in_days = var.log_retention_days
}

resource "aws_security_group" "ucp" {
  name        = "${local.name}-ucp"
  description = "UCP adapter traffic from the load balancer"
  vpc_id      = aws_vpc.main.id

  ingress {
    description     = "UCP from ALB"
    from_port       = 8081
    to_port         = 8081
    protocol        = "tcp"
    security_groups = [aws_security_group.alb.id]
  }

  ingress {
    description     = "Prometheus scrape from backend instance"
    from_port       = 8081
    to_port         = 8081
    protocol        = "tcp"
    security_groups = [aws_security_group.application.id]
  }

  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }
}

data "aws_iam_policy_document" "ucp_ec2_assume" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["ec2.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "ucp_application" {
  name               = "${local.name}-ucp-application"
  assume_role_policy = data.aws_iam_policy_document.ucp_ec2_assume.json
}

resource "aws_iam_role_policy_attachment" "ucp_ssm_core" {
  role       = aws_iam_role.ucp_application.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

data "aws_iam_policy_document" "ucp_application" {
  statement {
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  statement {
    actions = [
      "ecr:BatchCheckLayerAvailability",
      "ecr:BatchGetImage",
      "ecr:GetDownloadUrlForLayer"
    ]
    resources = [aws_ecr_repository.ucp.arn]
  }

  statement {
    actions   = ["ssm:GetParameter"]
    resources = [aws_ssm_parameter.ucp_image.arn]
  }

  statement {
    actions   = ["secretsmanager:GetSecretValue"]
    resources = [aws_secretsmanager_secret.ucp_runtime.arn]
  }

  statement {
    actions = [
      "logs:CreateLogStream",
      "logs:DescribeLogStreams",
      "logs:PutLogEvents"
    ]
    resources = ["${aws_cloudwatch_log_group.ucp.arn}:*"]
  }
}

resource "aws_iam_role_policy" "ucp_application" {
  name   = "ucp-runtime"
  role   = aws_iam_role.ucp_application.id
  policy = data.aws_iam_policy_document.ucp_application.json
}

resource "aws_iam_instance_profile" "ucp_application" {
  name = "${local.name}-ucp-application"
  role = aws_iam_role.ucp_application.name
}

resource "random_password" "ucp_webhook" {
  length  = 48
  special = false
}

resource "aws_secretsmanager_secret" "ucp_runtime" {
  name                    = "${local.name}/ucp/runtime"
  recovery_window_in_days = var.environment == "production" ? 30 : 0
}

resource "aws_secretsmanager_secret_version" "ucp_runtime" {
  secret_id = aws_secretsmanager_secret.ucp_runtime.id
  secret_string = jsonencode({
    SERVER_PORT                               = "8081"
    SERVER_FORWARD_HEADERS_STRATEGY           = "framework"
    SPRING_PROFILES_ACTIVE                    = "prod"
    UCP_POSTGRES_HOST                         = aws_db_instance.postgres.address
    UCP_POSTGRES_PORT                         = tostring(aws_db_instance.postgres.port)
    UCP_POSTGRES_DB                           = "aionn_ucp"
    UCP_POSTGRES_USER                         = aws_db_instance.postgres.username
    UCP_POSTGRES_PASSWORD                     = random_password.database.result
    REDIS_HOST                                = aws_elasticache_replication_group.redis.primary_endpoint_address
    REDIS_PORT                                = "6379"
    REDIS_PASSWORD                            = random_password.redis.result
    SPRING_DATA_REDIS_SSL_ENABLED             = "true"
    UCP_REDIS_DATABASE                        = "1"
    COMMERCE_BASE_URL                         = "https://api.tuantranpro.id.vn"
    COMMERCE_TRANSPORT                        = "grpc"
    COMMERCE_GRPC_TARGET                      = local.ucp_grpc_target
    COMMERCE_GRPC_DEADLINE_MS                 = "10000"
    COMMERCE_INTERNAL_TOKEN                   = lookup(var.secret_values, "INTERNAL_UCP_TOKEN", "")
    UCP_INTERNAL_TOKEN                        = lookup(var.secret_values, "INTERNAL_UCP_TOKEN", "")
    UCP_REST_ENDPOINT                         = "https://api.tuantranpro.id.vn/ucp/v1"
    UCP_REQUIRE_HTTPS                         = "true"
    UCP_BUSINESS_NAME                         = "Aionn Commerce"
    UCP_MARKET_CURRENCY                       = "VND"
    UCP_SERVING_STOREFRONT_BASE_URL           = "https://tuantranpro.id.vn"
    UCP_WEBHOOK_SECRET                        = random_password.ucp_webhook.result
    UCP_METRICS_TOKEN                         = local.metrics_scrape_token
    MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE = "health,info,metrics,prometheus"
    FLYWAY_ENABLED                            = "true"
    JAVA_TOOL_OPTIONS                         = "-XX:MaxRAMPercentage=60.0 -XX:+ExitOnOutOfMemoryError"
  })
}

resource "aws_ssm_parameter" "ucp_image" {
  name      = "/${local.name}/ucp-image"
  type      = "String"
  value     = var.ucp_container_image != null ? var.ucp_container_image : "${aws_ecr_repository.ucp.repository_url}:bootstrap"
  overwrite = true
  tags      = local.common_tags

  lifecycle {
    ignore_changes = [value]
  }
}

resource "aws_ssm_parameter" "ucp_instance_id" {
  name  = "/${local.name}/ucp-instance-id"
  type  = "String"
  value = aws_instance.ucp.id
  tags  = local.common_tags
}

resource "aws_instance" "ucp" {
  ami                         = data.aws_ami.amazon_linux.id
  instance_type               = var.ucp_instance_type
  subnet_id                   = aws_subnet.public[0].id
  vpc_security_group_ids      = [aws_security_group.ucp.id]
  associate_public_ip_address = true
  iam_instance_profile        = aws_iam_instance_profile.ucp_application.name
  user_data_replace_on_change = true

  metadata_options {
    http_endpoint = "enabled"
    http_tokens   = "required"
  }

  root_block_device {
    volume_type           = "gp3"
    volume_size           = var.ec2_root_volume_size
    encrypted             = true
    delete_on_termination = true
  }

  user_data = templatefile("${path.module}/templates/ucp-user-data.sh.tftpl", {
    aws_region      = var.aws_region
    image_parameter = aws_ssm_parameter.ucp_image.name
    runtime_secret  = aws_secretsmanager_secret.ucp_runtime.arn
    log_group       = aws_cloudwatch_log_group.ucp.name
  })

  depends_on = [
    aws_ecr_repository.ucp,
    aws_iam_role_policy.ucp_application,
    aws_ssm_parameter.ucp_image,
    aws_secretsmanager_secret_version.ucp_runtime
  ]

  tags = { Name = "${local.name}-ucp" }
}

resource "aws_lb_target_group" "ucp" {
  name        = "${local.name}-ucp"
  port        = 8081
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

resource "aws_lb_target_group_attachment" "ucp" {
  target_group_arn = aws_lb_target_group.ucp.arn
  target_id        = aws_instance.ucp.id
  port             = 8081
}

resource "aws_lb_listener_rule" "ucp_internal_events" {
  listener_arn = local.ucp_listener_arn
  priority     = 5

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.ucp.arn
  }

  condition {
    path_pattern {
      values = ["/internal/ucp/events"]
    }
  }
}

resource "aws_lb_listener_rule" "ucp_public" {
  listener_arn = local.ucp_listener_arn
  priority     = 10

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.ucp.arn
  }

  condition {
    path_pattern {
      values = ["/ucp", "/ucp/*", "/.well-known/ucp"]
    }
  }
}

data "aws_iam_policy_document" "ucp_github_assume" {
  statement {
    actions = ["sts:AssumeRoleWithWebIdentity"]

    principals {
      type        = "Federated"
      identifiers = [aws_iam_openid_connect_provider.github.arn]
    }

    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:aud"
      values   = ["sts.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:sub"
      values = [
        # Repositories created after GitHub added immutable subject IDs.
        "repo:Aionn-Ecommerce-Platform@297654999/aionn-ucp@1493989721:ref:refs/heads/main",
        # Legacy subject without repository IDs.
        "repo:Aionn-Ecommerce-Platform/aionn-ucp:ref:refs/heads/main"
      ]
    }
  }
}

resource "aws_iam_role" "ucp_github_deploy" {
  name               = "${local.name}-ucp-github-deploy"
  assume_role_policy = data.aws_iam_policy_document.ucp_github_assume.json
  tags               = local.common_tags
}

data "aws_iam_policy_document" "ucp_github_deploy" {
  statement {
    sid       = "EcrLogin"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  statement {
    sid = "EcrPush"
    actions = [
      "ecr:BatchCheckLayerAvailability",
      "ecr:BatchGetImage",
      "ecr:CompleteLayerUpload",
      "ecr:DescribeImages",
      "ecr:InitiateLayerUpload",
      "ecr:PutImage",
      "ecr:UploadLayerPart"
    ]
    resources = [aws_ecr_repository.ucp.arn]
  }

  statement {
    sid = "ReleaseParameters"
    actions = [
      "ssm:GetParameter",
      "ssm:PutParameter"
    ]
    resources = [
      aws_ssm_parameter.ucp_image.arn,
      aws_ssm_parameter.ucp_instance_id.arn
    ]
  }

  statement {
    sid     = "RestartInstance"
    actions = ["ssm:SendCommand"]
    resources = [
      "arn:aws:ssm:${var.aws_region}::document/AWS-RunShellScript",
      aws_instance.ucp.arn
    ]
  }

  statement {
    sid       = "ReadCommandResult"
    actions   = ["ssm:GetCommandInvocation"]
    resources = ["*"]
  }
}

resource "aws_iam_role_policy" "ucp_github_deploy" {
  name   = "ucp-deploy"
  role   = aws_iam_role.ucp_github_deploy.id
  policy = data.aws_iam_policy_document.ucp_github_deploy.json
}
