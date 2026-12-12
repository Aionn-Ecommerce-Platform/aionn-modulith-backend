output "ecr_repository_url" {
  description = "ECR repository used by the backend release pipeline."
  value       = aws_ecr_repository.backend.repository_url
}

output "load_balancer_url" {
  description = "Public application endpoint."
  value       = "${var.certificate_arn == null ? "http" : "https"}://${aws_lb.application.dns_name}"
}

output "ec2_instance_id" {
  description = "Backend EC2 instance managed through Systems Manager."
  value       = aws_instance.application.id
}

output "ec2_public_ip" {
  description = "Development instance public IP used for outbound provider calls."
  value       = aws_instance.application.public_ip
}

output "runtime_secret_arn" {
  value = aws_secretsmanager_secret.runtime.arn
}

output "backend_image_parameter" {
  description = "SSM parameter that holds the image deployed on the next restart."
  value       = aws_ssm_parameter.backend_image.name
}

output "backend_instance_parameter" {
  description = "SSM parameter that resolves the backend instance for deploys."
  value       = aws_ssm_parameter.backend_instance_id.name
}

output "github_deploy_role_arn" {
  description = "Role assumed by the backend GitHub Actions deploy workflow."
  value       = aws_iam_role.github_deploy.arn
}

output "config_bucket" {
  description = "Versioned bucket holding terraform tfvars snapshots."
  value       = aws_s3_bucket.config.bucket
}

output "database_endpoint" {
  value     = aws_db_instance.postgres.endpoint
  sensitive = true
}

output "redis_endpoint" {
  value     = aws_elasticache_replication_group.redis.primary_endpoint_address
  sensitive = true
}