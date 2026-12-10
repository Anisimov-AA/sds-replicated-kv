# Image repositories: the database node and the load tester. Filled by scripts/push-images.sh.
resource "aws_ecr_repository" "app" {
  for_each             = toset(["kv-node", "load-tester"])
  name                 = "${var.project}/${each.key}"
  image_tag_mutability = "MUTABLE"
  force_delete         = true # allow terraform destroy with images inside
}

# The load tester uploads its CSVs to an S3 bucket. The bucket is NOT a terraform resource:
# in Learner Lab the AWS provider fails to read a bucket (s3:GetBucketObjectLockConfiguration
# is denied), so scripts/aws-experiments.sh creates it with the AWS CLI.
locals {
  results_bucket = "${var.project}-results-${data.aws_caller_identity.me.account_id}"
}
