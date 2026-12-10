#!/usr/bin/env bash
# Builds the kv-node and load-tester images and pushes them to ECR.
# Run after "terraform apply" created the repositories. Docker must be running.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
REGION="${AWS_REGION:-us-west-2}"
REGISTRY="$(aws sts get-caller-identity --query Account --output text).dkr.ecr.${REGION}.amazonaws.com"

aws ecr get-login-password --region "$REGION" | docker login --username AWS --password-stdin "$REGISTRY"

for name in kv-node load-tester; do
  image="${REGISTRY}/replicated-kv/${name}:latest"
  echo "=== ${name} -> ${image}"
  docker build -t "$image" "${ROOT}/${name}"
  docker push "$image"
done
