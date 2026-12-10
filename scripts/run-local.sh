#!/usr/bin/env bash
# All 16 runs on one machine with docker compose: 3 leader-follower configs + leaderless, 4 ratios each.
#   scripts/run-local.sh            (REQUESTS=1000 scripts/run-local.sh for a quicker pass)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
NODES=http://localhost:8080,http://localhost:8081,http://localhost:8082,http://localhost:8083,http://localhost:8084

# wait until every port answers a real HTTP 404 for an unknown key
wait_ready() {
  for port in "$@"; do
    until [ "$(curl -s -m 2 -o /dev/null -w '%{http_code}' "localhost:$port/kv?key=__ready__")" = 404 ]; do
      sleep 1
    done
  done
}

for wr in "5 1" "1 5" "3 3"; do
  set -- $wr
  W=$1 R=$2 docker compose -f docker-compose.leader.yml up -d --build
  wait_ready 8080 8081 8082 8083 8084
  scripts/run-ratios.sh "leader-w$1r$2" http://localhost:8080 "$NODES"
  docker compose -f docker-compose.leader.yml down
done

docker compose -f docker-compose.leaderless.yml up -d --build
wait_ready 8081 8082 8083 8084 8085 8080
scripts/run-ratios.sh "leaderless" http://localhost:8080 http://localhost:8080
docker compose -f docker-compose.leaderless.yml down
