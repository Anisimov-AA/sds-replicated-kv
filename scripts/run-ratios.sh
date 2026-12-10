#!/usr/bin/env bash
# Runs the load tester with the 4 write ratios against one running database.
#   scripts/run-ratios.sh <config-name> <write-url> [read-urls] [extra load-tester args...]
# Output: results/<config-name>-w<percent>.csv and .txt (summary)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JAR="$ROOT/load-tester/target/load-tester.jar"
NAME="$1"; WRITE_URL="$2"; READ_URLS="${3:-$2}"; shift $(( $# < 3 ? $# : 3 ))
REQUESTS="${REQUESTS:-3000}"

[ -f "$JAR" ] || (cd "$ROOT/load-tester" && ./mvnw -q package)
mkdir -p "$ROOT/results"

for ratio in 0.01 0.1 0.5 0.9; do
  pct=$(awk "BEGIN { printf \"%02d\", $ratio * 100 }")
  out="$ROOT/results/${NAME}-w${pct}"
  echo "=== $NAME, ${pct}% writes"
  java -jar "$JAR" --write-url "$WRITE_URL" --read-urls "$READ_URLS" \
       --write-ratio "$ratio" --requests "$REQUESTS" --out "$out.csv" "$@" | tee "$out.txt"
done
