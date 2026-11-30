#!/usr/bin/env bash
# Smoke test of an OSRM server for TMS: one route in Lima, one in Guayaquil, one 3x3 table.
#   scripts/ops/osrm/smoke-test.sh http://localhost:5000
set -euo pipefail
BASE="${1:-http://localhost:5000}"
check() { echo "--> $1"; curl -fsS "$BASE$1" | grep -q '"code":"Ok"' && echo "    OK"; }
check "/route/v1/driving/-77.0428,-12.0464;-77.1328,-12.0528?overview=false"
check "/route/v1/driving/-79.8862,-2.1894;-79.9000,-2.1500?overview=false" || echo "    (Ecuador not in this graph?)"
check "/table/v1/driving/-77.0428,-12.0464;-77.1328,-12.0528;-77.0300,-12.1200?annotations=duration,distance"
