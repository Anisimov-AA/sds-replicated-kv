variable "aws_region" {
  description = "AWS region"
  type        = string
  default     = "us-west-2"
}

variable "project" {
  description = "Prefix for every resource name"
  type        = string
  default     = "replicated-kv"
}

variable "node_instance_type" {
  description = "EC2 type of the 5 database nodes"
  type        = string
  default     = "t3.micro"
}

variable "tester_instance_type" {
  description = "EC2 type of the load tester"
  type        = string
  default     = "t3.small"
}

# Starting config of the nodes. scripts/aws-experiments.sh switches it later without new instances.
variable "db_mode" {
  description = "leader-follower or leaderless"
  type        = string
  default     = "leader-follower"
}

variable "write_quorum" {
  description = "W (leaderless always uses 5)"
  type        = number
  default     = 5
}

variable "read_quorum" {
  description = "R (leaderless always uses 1)"
  type        = number
  default     = 1
}
