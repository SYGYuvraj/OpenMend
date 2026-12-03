#!/usr/bin/env sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
javac -d "$OUT" \
  "$ROOT/src/main/java/dev/openmend/client/SwapPlanner.java" \
  "$ROOT/tools/SwapPlannerSelfTest.java"
java -cp "$OUT" SwapPlannerSelfTest
