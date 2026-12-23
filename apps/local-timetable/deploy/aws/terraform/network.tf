resource "aws_security_group" "ec2" {
  name = "${local.name}-ec2"
  # AWS cannot edit a description, only replace the group, so this wording is out of date.
  description = "urt-lt EC2: SSM admin; API :8080 only if open_api_to_internet (JWT is origin lock)"
  vpc_id      = data.aws_vpc.default.id

  # No SSH — prefer SSM Session Manager.

  dynamic "ingress" {
    for_each = aws_security_group.vpc_link
    content {
      description     = "Server API, from the API Gateway private route only"
      from_port       = 8080
      to_port         = 8080
      protocol        = "tcp"
      security_groups = [ingress.value.id]
    }
  }

  egress {
    description = "All egress (dnf, DNS, HTTPS, Kafka :9092)"
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }

  tags = {
    Name = "${local.name}-ec2"
  }
}
