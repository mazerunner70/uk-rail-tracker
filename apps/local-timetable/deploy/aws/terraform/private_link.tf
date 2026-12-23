# Private route from API Gateway to the server, so port 8080 is never open to the internet.
# Cloud Map tells the gateway the server's private address. This avoids the fixed cost of a
# load balancer. Decision: docs/kdd/007-aws-deployment.md, Origin lock.

# API Gateway VPC links are not offered in every London zone (euw2-az4 is left out).
data "aws_subnets" "vpc_link" {
  filter {
    name   = "vpc-id"
    values = [data.aws_vpc.default.id]
  }

  filter {
    name   = "default-for-az"
    values = ["true"]
  }

  filter {
    name   = "availability-zone-id"
    values = ["euw2-az1", "euw2-az2", "euw2-az3"]
  }
}

resource "aws_security_group" "vpc_link" {
  count = var.enable_front_door ? 1 : 0

  name        = "${local.name}-vpc-link"
  description = "API Gateway private route to the server"
  vpc_id      = data.aws_vpc.default.id

  egress {
    description = "Server API"
    from_port   = 8080
    to_port     = 8080
    protocol    = "tcp"
    cidr_blocks = [data.aws_vpc.default.cidr_block]
  }

  tags = {
    Name = "${local.name}-vpc-link"
  }
}

resource "aws_apigatewayv2_vpc_link" "server" {
  count = var.enable_front_door ? 1 : 0

  name               = "${local.name}-server"
  subnet_ids         = data.aws_subnets.vpc_link.ids
  security_group_ids = [aws_security_group.vpc_link[0].id]
}

resource "aws_service_discovery_http_namespace" "main" {
  count = var.enable_front_door ? 1 : 0

  name = local.name
}

resource "aws_service_discovery_service" "server" {
  count = var.enable_front_door ? 1 : 0

  name         = "server"
  namespace_id = aws_service_discovery_http_namespace.main[0].id
}

resource "aws_service_discovery_instance" "server" {
  count = var.enable_front_door ? 1 : 0

  instance_id = "server"
  service_id  = aws_service_discovery_service.server[0].id

  attributes = {
    AWS_INSTANCE_IPV4 = aws_instance.server.private_ip
    AWS_INSTANCE_PORT = "8080"
  }
}
