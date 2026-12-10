# Five database nodes, one EC2 each, with fixed private IPs (node 0 = leader in leader-follower mode).
resource "aws_instance" "node" {
  count                  = 5
  ami                    = data.aws_ssm_parameter.al2023.value
  instance_type          = var.node_instance_type
  subnet_id              = data.aws_subnet.nodes.id
  private_ip             = local.node_ips[count.index]
  vpc_security_group_ids = [aws_security_group.nodes.id]
  iam_instance_profile   = data.aws_iam_instance_profile.lab.name

  user_data = templatefile("${path.module}/node-init.sh.tftpl", {
    region     = var.aws_region
    registry   = local.registry
    image      = "${aws_ecr_repository.app["kv-node"].repository_url}:latest"
    node_index = count.index
    node_urls  = join(" ", local.node_urls)
    db_mode    = var.db_mode
    w          = var.write_quorum
    r          = var.read_quorum
  })

  tags = {
    Name = "${var.project}-node-${count.index}"
    Role = "kv-node"
  }
}

# Leaderless: one ALB in front of all 5 nodes, round-robin.
resource "aws_lb" "main" {
  name               = "${var.project}-alb"
  load_balancer_type = "application"
  security_groups    = [aws_security_group.alb.id]
  subnets            = data.aws_subnets.default.ids
}

resource "aws_lb_target_group" "nodes" {
  name                 = "${var.project}-nodes"
  port                 = 8080
  protocol             = "HTTP"
  target_type          = "instance"
  vpc_id               = data.aws_vpc.default.id
  deregistration_delay = 5

  # an unknown key answers 404 on a healthy node
  health_check {
    path                = "/kv?key=__health__"
    matcher             = "200,404"
    interval            = 10
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }
}

resource "aws_lb_target_group_attachment" "node" {
  count            = 5
  target_group_arn = aws_lb_target_group.nodes.arn
  target_id        = aws_instance.node[count.index].id
  port             = 8080
}

resource "aws_lb_listener" "http" {
  load_balancer_arn = aws_lb.main.arn
  port              = 80
  protocol          = "HTTP"

  default_action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.nodes.arn
  }
}
