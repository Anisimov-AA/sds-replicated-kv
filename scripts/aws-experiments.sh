#!/usr/bin/env bash
# The 16 load-test runs on AWS, driven from a laptop through SSM (no SSH):
# for each config, restart the 5 nodes with it, run the 4 write ratios on the tester EC2,
# then download every CSV from S3 into results-aws/.
#   scripts/aws-experiments.sh                 all 4 configs
#   scripts/aws-experiments.sh leader-w3r3     only some of them
#   REQUESTS=3000 scripts/aws-experiments.sh
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
REGION="${AWS_REGION:-us-west-2}"
REQUESTS="${REQUESTS:-3000}"
tf() { terraform -chdir="$ROOT/terraform" output -raw "$1"; }

NODE_IDS=$(tf node_ids)
TESTER=$(tf tester_id)
LEADER=$(tf leader_url)
NODES=$(tf node_urls)
ALB=$(tf alb_url)
BUCKET=$(tf results_bucket)
aws s3api head-bucket --bucket "$BUCKET" >/dev/null 2>&1 || aws s3 mb "s3://$BUCKET" --region "$REGION"

# run a shell command on instances through SSM and wait until it finishes
# (JSON parameters: the comma-separated node list must stay one command; cmd has no double quotes)
remote() {
  local ids="$1" cmd="$2" timeout="${3:-600}"
  local id
  id=$(aws ssm send-command --region "$REGION" --document-name AWS-RunShellScript \
        --instance-ids $ids --timeout-seconds 60 \
        --parameters "{\"commands\":[\"$cmd\"],\"executionTimeout\":[\"$timeout\"]}" \
        --query Command.CommandId --output text)
  for i in $ids; do
    while true; do
      status=$(aws ssm get-command-invocation --region "$REGION" --command-id "$id" --instance-id "$i" \
                 --query Status --output text 2>/dev/null || echo Pending)
      case "$status" in
        Success) break ;;
        Pending|InProgress|Delayed) sleep 5 ;;
        *) echo "command on $i: $status"
           aws ssm get-command-invocation --region "$REGION" --command-id "$id" --instance-id "$i" \
             --query StandardErrorContent --output text
           return 1 ;;
      esac
    done
  done
}

# config name -> mode W R, write url, read urls
run_config() {
  local name="$1"
  case "$name" in
    leader-w5r1) set -- leader-follower 5 1 "$LEADER" "$NODES" ;;
    leader-w1r5) set -- leader-follower 1 5 "$LEADER" "$NODES" ;;
    leader-w3r3) set -- leader-follower 3 3 "$LEADER" "$NODES" ;;
    leaderless)  set -- leaderless 5 1 "$ALB" "$ALB" ;;
    *) echo "unknown config $name"; exit 1 ;;
  esac
  echo "=== $name: restarting nodes ($1 W=$2 R=$3)"
  remote "$NODE_IDS" "/opt/kv/start-node.sh $1 $2 $3 && until curl -s -o /dev/null -w '%{http_code}' localhost:8080/kv?key=__ready__ | grep -q 404; do sleep 1; done"
  sleep 20   # let the ALB health checks see the restarted nodes
  echo "=== $name: load test, $REQUESTS requests per ratio"
  remote "$TESTER" "/opt/kv/run-ratios.sh $name $4 $5 $REQUESTS" 3600
}

configs=("$@")
[ ${#configs[@]} -eq 0 ] && configs=(leader-w5r1 leader-w1r5 leader-w3r3 leaderless)
for c in "${configs[@]}"; do
  run_config "$c"
done

mkdir -p "$ROOT/results-aws"
aws s3 sync "s3://$BUCKET/results/" "$ROOT/results-aws/" --region "$REGION"
grep -h "stale reads\|=== \|write ratio" "$ROOT"/results-aws/*.txt || true
echo "CSVs in results-aws/, graphs: py plot/plot.py results-aws plots"
