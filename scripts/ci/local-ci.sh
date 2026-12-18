#!/usr/bin/env bash
# shellcheck disable=SC2329  # stage functions are invoked indirectly: stage "<name>" <function>
# Runs .github/workflows/ci.yml locally, job by job and step by step, with the same commands and the
# same placeholder VITE_* values - so "CI would pass" is something you can show before a runner ever
# sees the branch. When a step changes in ci.yml, change it here in the same commit.
#
# USAGE
#   scripts/ci/local-ci.sh [--skip-backend] [--skip-e2e] [--skip-security] [--base <git ref>]
#
#   --skip-backend   the ~15 minute Maven suite (Testcontainers; needs Docker)
#   --skip-e2e       Playwright against the built bundle (needs a Chromium for the installed
#                    @playwright/test: npx playwright install chromium)
#   --skip-security  npm audit + Trivy (Trivy: local binary if installed, else the pinned image)
#   --base           base ref for the migration immutability check (default: as check-migrations.sh)
#
# Every stage runs even if an earlier one failed, and the summary lists each with its time. Logs go to
# $LOCAL_CI_LOG_DIR (default: a fresh directory under $TMPDIR), one file per stage.
#
# EXIT 0 every stage that ran passed . 1 otherwise
set -uo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
FRONTEND="$REPO_ROOT/frontend/tms-web"
BACKEND="$REPO_ROOT/backend/tms-api"

# Must match env: in .github/workflows/ci.yml.
export CI_VITE_API_BASE_URL="https://tms-api.ci.invalid/api/v1"
export CI_VITE_SUPABASE_URL="https://ci.supabase.invalid"
export CI_VITE_SUPABASE_ANON_KEY="ci-placeholder-anon-key-not-a-credential"
TRIVY_IMAGE="aquasec/trivy:0.74.0@sha256:62b1e65e8869bc4b4c6aa4fa2b21595256c7c2f6018a9d9ad61caf87187c1969"

SKIP_BACKEND=0; SKIP_E2E=0; SKIP_SECURITY=0; BASE_ARGS=()
while [ $# -gt 0 ]; do
  case "$1" in
    --skip-backend) SKIP_BACKEND=1; shift ;;
    --skip-e2e) SKIP_E2E=1; shift ;;
    --skip-security) SKIP_SECURITY=1; shift ;;
    --base) BASE_ARGS=(--base "${2:-}"); shift 2 ;;
    -h|--help) sed -n '3,20p' "$0"; exit 0 ;;
    *) printf 'unknown argument: %s\n' "$1" >&2; exit 2 ;;
  esac
done

LOG_DIR="${LOCAL_CI_LOG_DIR:-$(mktemp -d "${TMPDIR:-/tmp}/tms-local-ci.XXXXXX")}"
mkdir -p "$LOG_DIR"
SUMMARY=()
FAILED=0

# stage <name> <command...>: runs it with output to <log>, records verdict and seconds.
stage() {
  local name="$1"; shift
  local log started
  log="$LOG_DIR/$(printf '%s' "$name" | tr ' /:' '___').log"
  started=$SECONDS
  printf '\033[1;34m==>\033[0m %-55s ' "$name"
  if "$@" >"$log" 2>&1; then
    printf '\033[1;32mok\033[0m   %4ss\n' "$((SECONDS - started))"
    SUMMARY+=("ok    $(printf '%5ss' "$((SECONDS - started))")  $name")
  else
    printf '\033[1;31mFAIL\033[0m %4ss  (log: %s)\n' "$((SECONDS - started))" "$log"
    tail -25 "$log" | sed 's/^/      /'
    SUMMARY+=("FAIL  $(printf '%5ss' "$((SECONDS - started))")  $name   -> $log")
    FAILED=1
  fi
}
skip() { SUMMARY+=("skip         $1"); printf '\033[1;33m--  \033[0m %-55s skipped\n' "$1"; }

in_frontend() { (cd "$FRONTEND" && "$@"); }
with_ci_env() {
  VITE_API_BASE_URL="$CI_VITE_API_BASE_URL" VITE_SUPABASE_URL="$CI_VITE_SUPABASE_URL" \
    VITE_SUPABASE_ANON_KEY="$CI_VITE_SUPABASE_ANON_KEY" "$@"
}

# --- job: migrations --------------------------------------------------------------------------
stage "migrations: conventions and immutability" bash "$REPO_ROOT/scripts/ci/check-migrations.sh" ${BASE_ARGS[@]+"${BASE_ARGS[@]}"}

# --- job: ops ---------------------------------------------------------------------------------
shellcheck_scripts() { (cd "$REPO_ROOT" && shellcheck -S warning scripts/ci/*.sh scripts/ops/*.sh scripts/promote.sh); }
stage "ops: shellcheck scripts/ci scripts/ops" shellcheck_scripts
stage "ops: promtool rules + tests, dashboard queries" bash "$REPO_ROOT/scripts/ops/check-monitoring.sh"

# --- job: frontend ----------------------------------------------------------------------------
stage "frontend: npm ci" in_frontend npm ci --no-audit --no-fund
stage "frontend: generated API types match the contract" in_frontend npm run api:check
stage "frontend: typecheck" in_frontend npm run typecheck
stage "frontend: lint" in_frontend npm run lint
stage "frontend: unit tests (vitest, junit report)" in_frontend npx vitest run --reporter=default \
  --reporter=junit --outputFile.junit=test-results/vitest-junit.xml

gate_refuses_empty() {
  if env -u VITE_API_BASE_URL -u VITE_SUPABASE_URL -u VITE_SUPABASE_ANON_KEY \
      bash "$REPO_ROOT/scripts/ci/check-frontend-env.sh" >/dev/null 2>&1; then
    echo "check-frontend-env.sh accepted a configuration with no VITE_API_BASE_URL"; return 1
  fi
  echo "refused, as it must"
}
stage "frontend: env gate refuses an empty configuration" in_frontend gate_refuses_empty

build_and_assert() {
  bash ../../scripts/ci/check-frontend-env.sh &&
    npm run build &&
    bash ../../scripts/ci/write-release-manifest.sh dist &&
    bash ../../scripts/ci/assert-frontend-bundle.sh dist &&
    cat dist/release.json
}
stage "frontend: env gate, build, release stamp, bundle assertion" in_frontend with_ci_env build_and_assert

# --- job: e2e ---------------------------------------------------------------------------------
if [ "$SKIP_E2E" = 1 ]; then skip "e2e: playwright (built bundle, unauthenticated)"
else
  # CI=1 makes Playwright behave as on the runner: forbidOnly, retries 1, 2 workers, its own server.
  stage "e2e: playwright (built bundle, unauthenticated)" in_frontend env CI=1 \
    VITE_API_BASE_URL="$CI_VITE_API_BASE_URL" VITE_SUPABASE_URL="$CI_VITE_SUPABASE_URL" \
    VITE_SUPABASE_ANON_KEY="$CI_VITE_SUPABASE_ANON_KEY" npm run e2e
fi

# --- job: security ----------------------------------------------------------------------------
trivy_scan() {
  local target="$1"
  if command -v trivy >/dev/null 2>&1; then
    trivy fs --scanners vuln --severity HIGH,CRITICAL --ignore-unfixed --exit-code 1 --no-progress "$REPO_ROOT/$target"
  else
    docker run --rm -v "$REPO_ROOT:/src:ro" "$TRIVY_IMAGE" fs --scanners vuln --severity HIGH,CRITICAL \
      --ignore-unfixed --exit-code 1 --no-progress "/src/$target"
  fi
}
if [ "$SKIP_SECURITY" = 1 ]; then skip "security: npm audit + trivy"
else
  stage "security: npm audit --omit=dev --audit-level=high" in_frontend npm audit --omit=dev --audit-level=high
  stage "security: trivy backend/tms-api/pom.xml" trivy_scan backend/tms-api/pom.xml
  stage "security: trivy frontend/tms-web/package-lock.json" trivy_scan frontend/tms-web/package-lock.json
fi

# --- job: backend -----------------------------------------------------------------------------
integration_tests_ran() {
  local reports="$BACKEND/target/surefire-reports" total skipped
  total=$(find "$reports" -name 'TEST-*IntegrationTest.xml' | wc -l | tr -d ' ')
  skipped=$(grep -l 'skipped="[1-9]' "$reports"/TEST-*IntegrationTest.xml 2>/dev/null | wc -l | tr -d ' ')
  echo "integration test classes: $total, with skipped tests: $skipped"
  [ "$total" -gt 0 ] && [ "$skipped" -lt "$total" ]
}
backend_summary() {
  local reports="$BACKEND/target/surefire-reports"
  python3 - "$reports" <<'PY'
import glob, sys, xml.etree.ElementTree as ET
t = f = e = s = 0
for path in glob.glob(sys.argv[1] + "/TEST-*.xml"):
    r = ET.parse(path).getroot()
    t += int(r.get("tests", 0)); f += int(r.get("failures", 0)); e += int(r.get("errors", 0)); s += int(r.get("skipped", 0))
print(f"tests={t} failures={f} errors={e} skipped={s}")
PY
}
if [ "$SKIP_BACKEND" = 1 ]; then skip "backend: ./mvnw -B -ntp verify"
else
  stage "backend: docker reachable for Testcontainers" docker info --format '{{.ServerVersion}}'
  stage "backend: ./mvnw -B -ntp verify (full suite)" bash -c "cd '$BACKEND' && ./mvnw -B -ntp verify"
  stage "backend: integration tests actually ran" integration_tests_ran
  stage "backend: OpenAPI contract matches openapi/tms-api.json" in_frontend npm run api:spec:check
  BACKEND_TOTALS="$(backend_summary 2>/dev/null || true)"
fi

echo
echo "local CI summary ($(date -u '+%Y-%m-%dT%H:%M:%SZ'), commit $(git -C "$REPO_ROOT" rev-parse --short HEAD), logs: $LOG_DIR)"
for line in "${SUMMARY[@]}"; do printf '  %s\n' "$line"; done
[ -n "${BACKEND_TOTALS:-}" ] && printf '  backend surefire totals: %s\n' "$BACKEND_TOTALS"
exit "$FAILED"
