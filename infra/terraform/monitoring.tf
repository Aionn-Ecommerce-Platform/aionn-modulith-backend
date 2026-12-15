resource "random_password" "metrics_scrape_token" {
  length  = 48
  special = false
}

resource "random_password" "grafana_admin" {
  length  = 32
  special = false
}

resource "aws_security_group_rule" "application_monitoring_from_alb" {
  type                     = "ingress"
  description              = "Grafana from the application load balancer"
  from_port                = 3001
  to_port                  = 3001
  protocol                 = "tcp"
  security_group_id        = aws_security_group.application.id
  source_security_group_id = aws_security_group.alb.id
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
