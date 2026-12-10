terraform {
  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.0"
    }
  }
  required_version = ">= 1.0"
}

provider "aws" {
  region = var.aws_region
}

# Learner Lab: default VPC, pre-created LabInstanceProfile (lets EC2 pull from ECR, use S3 and SSM)
data "aws_vpc" "default" {
  default = true
}

data "aws_subnets" "default" {
  filter {
    name   = "vpc-id"
    values = [data.aws_vpc.default.id]
  }
  filter {
    name   = "default-for-az"
    values = ["true"]
  }
}

# all database nodes live in one subnet, so their private IPs can be fixed in advance
data "aws_subnet" "nodes" {
  id = sort(data.aws_subnets.default.ids)[0]
}

data "aws_iam_instance_profile" "lab" {
  name = "LabInstanceProfile"
}

data "aws_ssm_parameter" "al2023" {
  name = "/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-x86_64"
}

data "aws_caller_identity" "me" {}

locals {
  registry = "${data.aws_caller_identity.me.account_id}.dkr.ecr.${var.aws_region}.amazonaws.com"
  # node 0 is the leader in leader-follower mode
  node_ips  = [for i in range(5) : cidrhost(data.aws_subnet.nodes.cidr_block, 20 + i)]
  node_urls = [for ip in local.node_ips : "http://${ip}:8080"]
}
