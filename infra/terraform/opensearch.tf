data "aws_iam_policy_document" "opensearch_ec2_assume" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["ec2.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "opensearch" {
  name               = "${local.name}-opensearch"
  assume_role_policy = data.aws_iam_policy_document.opensearch_ec2_assume.json
  tags               = local.common_tags
}

resource "aws_iam_role_policy_attachment" "opensearch_ssm_core" {
  role       = aws_iam_role.opensearch.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

resource "aws_iam_instance_profile" "opensearch" {
  name = "${local.name}-opensearch"
  role = aws_iam_role.opensearch.name
}

resource "aws_security_group" "opensearch" {
  name        = "${local.name}-opensearch"
  description = "Self-hosted OpenSearch catalog index traffic from backend"
  vpc_id      = aws_vpc.main.id

  ingress {
    description     = "OpenSearch HTTP from backend"
    from_port       = 9200
    to_port         = 9200
    protocol        = "tcp"
    security_groups = [aws_security_group.application.id]
  }

  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }

  tags = { Name = "${local.name}-opensearch" }
}

resource "aws_instance" "opensearch" {
  ami                         = data.aws_ami.amazon_linux.id
  instance_type               = var.opensearch_instance_type
  subnet_id                   = aws_subnet.public[0].id
  private_ip                  = local.opensearch_private_ip
  vpc_security_group_ids      = [aws_security_group.opensearch.id]
  associate_public_ip_address = true
  iam_instance_profile        = aws_iam_instance_profile.opensearch.name
  user_data_replace_on_change = true

  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 2
  }

  root_block_device {
    volume_type           = "gp3"
    volume_size           = var.opensearch_volume_size
    encrypted             = true
    delete_on_termination = true
  }

  user_data = file("${path.module}/templates/opensearch-user-data.sh.tftpl")

  depends_on = [
    aws_iam_role_policy_attachment.opensearch_ssm_core
  ]

  tags = { Name = "${local.name}-opensearch" }
}
