# One EC2 for the load tester, in the same subnet as the nodes (short network path).
resource "aws_instance" "tester" {
  ami                    = data.aws_ssm_parameter.al2023.value
  instance_type          = var.tester_instance_type
  subnet_id              = data.aws_subnet.nodes.id
  vpc_security_group_ids = [aws_security_group.nodes.id]
  iam_instance_profile   = data.aws_iam_instance_profile.lab.name

  user_data = templatefile("${path.module}/tester-init.sh.tftpl", {
    region   = var.aws_region
    registry = local.registry
    image    = "${aws_ecr_repository.app["load-tester"].repository_url}:latest"
    bucket   = aws_s3_bucket.results.bucket
  })

  tags = {
    Name = "${var.project}-tester"
    Role = "load-tester"
  }
}
