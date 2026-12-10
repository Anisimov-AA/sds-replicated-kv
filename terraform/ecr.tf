# Image repositories: the database node and the load tester. Filled by scripts/push-images.sh.
resource "aws_ecr_repository" "app" {
  for_each             = toset(["kv-node", "load-tester"])
  name                 = "${var.project}/${each.key}"
  image_tag_mutability = "MUTABLE"
  force_delete         = true # allow terraform destroy with images inside
}

# The load tester uploads its CSVs here, scripts/aws-experiments.sh downloads them.
resource "aws_s3_bucket" "results" {
  bucket_prefix = "${var.project}-results-"
  force_destroy = true
}
