locals {
  name = "aionn-${var.environment}"

  common_tags = {
    Application = "aionn"
    Environment = var.environment
    ManagedBy   = "terraform"
  }

  public_subnet_cidrs  = [cidrsubnet(var.vpc_cidr, 8, 0), cidrsubnet(var.vpc_cidr, 8, 1)]
  private_subnet_cidrs = [cidrsubnet(var.vpc_cidr, 8, 10), cidrsubnet(var.vpc_cidr, 8, 11)]

  backend_private_ip    = cidrhost(aws_subnet.public[0].cidr_block, 10)
  ucp_grpc_target       = "${local.backend_private_ip}:9091"
  opensearch_private_ip = cidrhost(aws_subnet.public[0].cidr_block, 20)

  metrics_scrape_token = (
    try(var.secret_values["METRICS_SCRAPE_TOKEN"], null) != null
    && try(var.secret_values["METRICS_SCRAPE_TOKEN"], "") != ""
    ? var.secret_values["METRICS_SCRAPE_TOKEN"]
    : random_password.metrics_scrape_token.result
  )

  runtime_environment = {
    SPRING_PROFILES_ACTIVE         = "prod"
    SERVER_PORT                    = "8080"
    FLYWAY_ENABLED                 = "true"
    REDIS_HOST                     = aws_elasticache_replication_group.redis.primary_endpoint_address
    REDIS_LOCAL_PORT               = "6379"
    SPRING_DATA_REDIS_SSL_ENABLED  = "true"
    SECURITY_CORS_ALLOWED_ORIGINS  = var.allowed_cors_origins
    CHAT_WS_ALLOWED_ORIGINS        = var.allowed_cors_origins
    CATALOG_SEARCH_PROVIDER        = "opensearch"
    CATALOG_SEARCH_OPENSEARCH_HOST = local.opensearch_private_ip
    CATALOG_SEARCH_OPENSEARCH_PORT = "9200"
    UCP_GRPC_ENABLED               = "true"
    UCP_GRPC_PORT                  = "9091"
    LOG_LEVEL                      = "INFO"
  }
}