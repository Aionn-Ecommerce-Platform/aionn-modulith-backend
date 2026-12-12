data "aws_caller_identity" "current" {}

# The running image is resolved from this parameter at every service start, so
# releasing a new build only needs a parameter update plus a restart. Terraform
# seeds the value once and leaves later pipeline updates untouched.
resource "aws_ssm_parameter" "backend_image" {
  name      = "/${local.name}/backend-image"
  type      = "String"
  value     = var.container_image
  overwrite = true
  tags      = local.common_tags

  lifecycle {
    ignore_changes = [value]
  }
}

resource "aws_ssm_parameter" "backend_instance_id" {
  name  = "/${local.name}/backend-instance-id"
  type  = "String"
  value = aws_instance.application.id
  tags  = local.common_tags
}

# Versioned snapshot of the ignored tfvars file so the deployment inputs are
# recoverable even though they never enter git.
resource "aws_s3_bucket" "config" {
  bucket        = "${local.name}-config-${data.aws_caller_identity.current.account_id}"
  force_destroy = true
  tags          = local.common_tags
}

resource "aws_s3_bucket_versioning" "config" {
  bucket = aws_s3_bucket.config.id
  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "config" {
  bucket = aws_s3_bucket.config.id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

resource "aws_s3_bucket_public_access_block" "config" {
  bucket                  = aws_s3_bucket.config.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_object" "tfvars" {
  count = fileexists("${path.module}/staging.tfvars") ? 1 : 0

  bucket                 = aws_s3_bucket.config.id
  key                    = "terraform/${var.environment}/staging.tfvars"
  source                 = "${path.module}/staging.tfvars"
  etag                   = filemd5("${path.module}/staging.tfvars")
  server_side_encryption = "AES256"
  tags                   = local.common_tags
}

resource "aws_iam_openid_connect_provider" "github" {
  url            = "https://token.actions.githubusercontent.com"
  client_id_list = ["sts.amazonaws.com"]
  thumbprint_list = [
    "6938fd4d98bab03faadb97b34396831e3780aea1",
    "1c58a3a8518e8759bf075b76b750d4f2df264fcd"
  ]
  tags = local.common_tags
}

data "aws_iam_policy_document" "github_assume" {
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
      values   = ["repo:Aionn-Ecommerce-Platform/aionn-modulith-backend:ref:refs/heads/main"]
    }
  }
}

resource "aws_iam_role" "github_deploy" {
  name               = "${local.name}-github-deploy"
  assume_role_policy = data.aws_iam_policy_document.github_assume.json
  tags               = local.common_tags
}

data "aws_iam_policy_document" "github_deploy" {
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
    resources = [aws_ecr_repository.backend.arn]
  }

  statement {
    sid = "ReleaseParameters"
    actions = [
      "ssm:GetParameter",
      "ssm:PutParameter"
    ]
    resources = [
      aws_ssm_parameter.backend_image.arn,
      aws_ssm_parameter.backend_instance_id.arn
    ]
  }

  statement {
    sid     = "RestartInstance"
    actions = ["ssm:SendCommand"]
    resources = [
      "arn:aws:ssm:${var.aws_region}::document/AWS-RunShellScript",
      aws_instance.application.arn
    ]
  }

  statement {
    sid     = "ReadCommandResult"
    actions = ["ssm:GetCommandInvocation"]
    resources = [
      "arn:aws:ssm:${var.aws_region}:${data.aws_caller_identity.current.account_id}:*"
    ]
  }
}

resource "aws_iam_role_policy" "github_deploy" {
  name   = "backend-deploy"
  role   = aws_iam_role.github_deploy.id
  policy = data.aws_iam_policy_document.github_deploy.json
}
