locals {
  name = "aionn-${var.environment}"

  common_tags = {
    Application = "aionn"
    Environment = var.environment
    ManagedBy   = "terraform"
  }

  public_subnet_cidrs  = [cidrsubnet(var.vpc_cidr, 8, 0), cidrsubnet(var.vpc_cidr, 8, 1)]
  private_subnet_cidrs = [cidrsubnet(var.vpc_cidr, 8, 10), cidrsubnet(var.vpc_cidr, 8, 11)]

  runtime_environment = {
    SPRING_PROFILES_ACTIVE        = "prod"
    SERVER_PORT                   = "8080"
    FLYWAY_ENABLED                = "true"
    REDIS_HOST                    = aws_elasticache_replication_group.redis.primary_endpoint_address
    REDIS_LOCAL_PORT              = "6379"
    SPRING_DATA_REDIS_SSL_ENABLED = "true"
    CATALOG_SEARCH_PROVIDER       = "in-process"
    LOG_LEVEL                     = "INFO"
  }
}