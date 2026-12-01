#!/usr/bin/env bash
# Validates ops/monitoring/: the Prometheus config and alert rules with promtool (syntax, then the
# unit tests in alerts.test.yml), and the Grafana dashboard as JSON whose every query names only
# metrics the backend emits or that Spring Boot / the blackbox exporter provide.
#
# promtool: the local binary if installed, else the pinned prom/prometheus image (needs Docker).
#
# USAGE  scripts/ops/check-monitoring.sh          EXIT 0 all valid . 1 otherwise
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
DIR="$REPO_ROOT/ops/monitoring"
IMAGE="prom/prometheus:v3.5.0@sha256:63805ebb8d2b3920190daf1cb14a60871b16fd38bed42b857a3182bc621f4996"

run_promtool() {
  if command -v promtool >/dev/null 2>&1; then
    (cd "$DIR" && command promtool "$@")
  else
    docker run --rm --entrypoint promtool -v "$DIR:/m:ro" -w /m "$IMAGE" "$@"
  fi
}

run_promtool check config --syntax-only prometheus.yml
run_promtool check rules alerts.yml
run_promtool test rules alerts.test.yml

# Every tms_* metric a query names must be one the code emits (the catalogue MetricCatalogueTest
# guards), so a renamed counter cannot leave a dashboard panel or an alert silently empty.
python3 -I - "$DIR" "$REPO_ROOT/docs/operations/OBSERVABILITY.md" <<'PY'
import json, re, sys
directory, catalogue_path = sys.argv[1], sys.argv[2]
catalogue = open(catalogue_path, encoding="utf-8").read()
documented = {m.replace(".", "_") for m in re.findall(r"`(tms\.[a-z0-9_.]+)`", catalogue)}

def known(name):
    base = re.sub(r"_(total|bucket|count|sum|max|seconds|seconds_count|seconds_sum|seconds_max|seconds_bucket)$", "", name)
    base = re.sub(r"_seconds$", "", base)
    return any(base == d or base.startswith(d + "_") or d.startswith(base) for d in documented)

dashboard = json.load(open(f"{directory}/grafana-dashboard-tms.json", encoding="utf-8"))
exprs = [t["expr"] for p in dashboard["panels"] for t in p.get("targets", [])]
exprs += [a["expr"] for a in dashboard.get("annotations", {}).get("list", []) if "expr" in a]
exprs.append(open(f"{directory}/alerts.yml", encoding="utf-8").read())
unknown = sorted({m for e in exprs for m in re.findall(r"\btms_[a-z0-9_]+", e) if not known(m)})
if unknown:
    print("[fail] tms_* metrics queried but not emitted/catalogued:", ", ".join(unknown))
    sys.exit(1)
print(f"[ ok ] dashboard: {len(dashboard['panels'])} panels, every tms_* metric in the queries is catalogued")
PY
