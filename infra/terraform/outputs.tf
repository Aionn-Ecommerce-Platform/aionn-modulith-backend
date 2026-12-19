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

output "monitoring_url" {
  description = "Public Grafana dashboard URL."
  value       = var.monitoring_root_url
}

output "grafana_admin_password" {
  description = "Initial Grafana admin password; rotate after first login."
  value       = random_password.grafana_admin.result
  sensitive   = true
}

output "github_deploy_role_arn" {
  description = "Role assumed by the backend GitHub Actions deploy workflow."
  value       = aws_iam_role.github_deploy.arn
}

output "config_bucket" {
  description = "Versioned bucket holding terraform tfvars snapshots."
  value       = aws_s3_bucket.config.bucket
}

output "ucp_ecr_repository_url" {
  description = "ECR repository used by the UCP release pipeline."
  value       = aws_ecr_repository.ucp.repository_url
}

output "ucp_image_parameter" {
  description = "SSM parameter holding the UCP image deployed on the next restart."
  value       = aws_ssm_parameter.ucp_image.name
}

output "ucp_instance_parameter" {
  description = "SSM parameter that resolves the UCP instance for deploys."
  value       = aws_ssm_parameter.ucp_instance_id.name
}

output "ucp_instance_id" {
  value = aws_instance.ucp.id
}

output "ucp_github_deploy_role_arn" {
  description = "Role assumed by the UCP GitHub Actions deploy workflow."
  value       = aws_iam_role.ucp_github_deploy.arn
}

output "ucp_health_url" {
  description = "Public UCP discovery endpoint served through the ALB."
  value       = "https://api.tuantranpro.id.vn/.well-known/ucp"
}

output "opensearch_instance_id" {
  description = "EC2 instance running the self-hosted OpenSearch catalog index."
  value       = aws_instance.opensearch.id
}

output "opensearch_private_ip" {
  description = "Private IP of the self-hosted OpenSearch instance."
  value       = aws_instance.opensearch.private_ip
}

output "database_endpoint" {
  value     = aws_db_instance.postgres.endpoint
  sensitive = true
}

output "redis_endpoint" {
  value     = aws_elasticache_replication_group.redis.primary_endpoint_address
  sensitive = true
}