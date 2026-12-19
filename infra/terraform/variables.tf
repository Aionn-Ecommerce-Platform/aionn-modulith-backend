variable "aws_region" {
  description = "AWS region used by all resources."
  type        = string
  default     = "ap-southeast-1"
}

variable "environment" {
  description = "Deployment environment name."
  type        = string
  default     = "staging"

  validation {
    condition     = contains(["development", "staging"], var.environment)
    error_message = "environment must be development or staging."
  }
}

variable "vpc_cidr" {
  description = "CIDR range for the application VPC."
  type        = string
  default     = "10.20.0.0/16"

  validation {
    condition     = can(cidrnetmask(var.vpc_cidr)) && endswith(var.vpc_cidr, "/16")
    error_message = "vpc_cidr must be a valid IPv4 /16 CIDR so the derived subnets are /24."
  }
}

variable "container_image" {
  description = "Immutable ECR image reference, preferably pinned by sha256 digest."
  type        = string
}

variable "certificate_arn" {
  description = "ACM certificate ARN. Leave null for an HTTP-only staging deployment."
  type        = string
  default     = null
  nullable    = true
}

variable "allowed_cors_origins" {
  description = "Comma-separated browser origins accepted by the backend."
  type        = string
}

variable "ec2_instance_type" {
  description = "Free Plan eligible EC2 instance type used by the development backend."
  type        = string
  default     = "t3.small"

  validation {
    condition     = contains(["t3.micro", "t3.small", "c7i-flex.large", "m7i-flex.large"], var.ec2_instance_type)
    error_message = "Use an x86_64 EC2 instance type listed by AWS for the new Free Plan."
  }
}

variable "postgres_host_override" {
  description = "Optional PostgreSQL host. Point the backend at a restored demo baseline without replacing EC2."
  type        = string
  default     = null
  nullable    = true
}

variable "ucp_instance_type" {
  description = "EC2 instance type used by the standalone UCP adapter."
  type        = string
  default     = "t3.micro"

  validation {
    condition     = contains(["t3.micro", "t3.small"], var.ucp_instance_type)
    error_message = "Use t3.micro or t3.small for the UCP adapter."
  }
}

variable "ucp_container_image" {
  description = "Initial UCP image; releases update the SSM parameter afterwards."
  type        = string
  default     = null
  nullable    = true
}

variable "ec2_root_volume_size" {
  description = "EC2 gp3 root volume size in GiB."
  type        = number
  default     = 20
}

variable "opensearch_instance_type" {
  description = "EC2 instance type for the self-hosted single-node OpenSearch catalog index."
  type        = string
  default     = "t3.small"
}

variable "opensearch_volume_size" {
  description = "Root gp3 volume size in GiB for the OpenSearch EC2 instance."
  type        = number
  default     = 20
}

variable "db_instance_class" {
  description = "Free Plan eligible RDS PostgreSQL instance class."
  type        = string
  default     = "db.t4g.micro"

  validation {
    condition     = contains(["db.t3.micro", "db.t4g.micro"], var.db_instance_class)
    error_message = "RDS Free Plan supports db.t3.micro or db.t4g.micro for PostgreSQL."
  }
}

variable "db_allocated_storage" {
  description = "Initial RDS gp3 storage in GiB."
  type        = number
  default     = 20
}

variable "db_backup_retention_days" {
  description = "RDS point-in-time recovery retention period."
  type        = number
  default     = 7
}

variable "redis_node_type" {
  description = "ElastiCache Redis node type."
  type        = string
  default     = "cache.t4g.micro"
}

variable "log_retention_days" {
  description = "CloudWatch application log retention period."
  type        = number
  default     = 30
}

variable "alarm_email" {
  description = "Optional email subscribed to operational alarms. Confirmation is required."
  type        = string
  default     = null
  nullable    = true
}

variable "monitoring_root_url" {
  description = "External Grafana URL, including the /grafana/ subpath."
  type        = string
  default     = "https://api.tuantranpro.id.vn/grafana/"
}

variable "monitoring_alert_email" {
  description = "Email address that receives provisioned Grafana alert notifications."
  type        = string
  default     = "trananhtuan2005dh@gmail.com"
}

variable "secret_values" {
  description = "Initial runtime secrets. Supply through a local ignored tfvars file only."
  type        = map(string)
  sensitive   = true
  default     = {}
}
