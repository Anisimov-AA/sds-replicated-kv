# Load balancer: HTTP from anywhere (handy for curl from a laptop).
resource "aws_security_group" "alb" {
  name   = "${var.project}-alb-sg"
  vpc_id = data.aws_vpc.default.id

  ingress {
    from_port   = 80
    to_port     = 80
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
  }

  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }
}

# Nodes and load tester: HTTP 8080 between each other and from the ALB, nothing from outside.
# (Shell access goes through SSM, no SSH port needed.)
resource "aws_security_group" "nodes" {
  name   = "${var.project}-nodes-sg"
  vpc_id = data.aws_vpc.default.id

  ingress {
    description = "kv HTTP inside the VPC: node to node, load tester, ALB"
    from_port   = 8080
    to_port     = 8080
    protocol    = "tcp"
    cidr_blocks = [data.aws_vpc.default.cidr_block]
  }

  egress {
    description = "ECR, S3, SSM and other nodes"
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }
}
