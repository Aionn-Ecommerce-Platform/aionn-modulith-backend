resource "aws_secretsmanager_secret" "runtime" {
  name                    = "${local.name}/backend/runtime"
  recovery_window_in_days = var.environment == "production" ? 30 : 0
}

resource "aws_secretsmanager_secret_version" "runtime" {
  secret_id = aws_secretsmanager_secret.runtime.id
  secret_string = jsonencode(merge(var.secret_values, {
    SECURITY_CORS_ALLOWED_ORIGINS  = var.allowed_cors_origins
    CHAT_WS_ALLOWED_ORIGINS        = var.allowed_cors_origins
    IDENTITY_AUTH_COOKIE_SAME_SITE = "None"
    POSTGRES_HOST                  = coalesce(var.postgres_host_override, aws_db_instance.postgres.address)
    POSTGRES_LOCAL_PORT            = tostring(aws_db_instance.postgres.port)
    POSTGRES_DB                    = aws_db_instance.postgres.db_name
    POSTGRES_USER                  = aws_db_instance.postgres.username
    POSTGRES_PASSWORD              = random_password.database.result
    REDIS_PASSWORD                 = random_password.redis.result
  }))
}