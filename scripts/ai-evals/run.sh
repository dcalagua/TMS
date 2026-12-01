#!/usr/bin/env bash
# Runs the AI eval suite (docs/ai/EVALS.md).
#
#   scripts/ai-evals/run.sh                      # mock: offline, free, deterministic (default)
#   scripts/ai-evals/run.sh --features driver,ask
#   scripts/ai-evals/run.sh --live               # real Anthropic API: prints the cost estimate, then asks
#   scripts/ai-evals/run.sh --live --reps 3 --judge --yes
#
# Mock replays the answers recorded in each case through the real feature code and the graders; it proves
# the pipeline and the graders, not the model. Live sends the same cases to the model through the
# production adapter and costs money: it needs --live, a key in ANTHROPIC_API_KEY (or
# TMS_AI_ANTHROPIC_API_KEY), an explicit "y" after the estimate (or --yes), and never runs in CI unless
# --allow-ci. The key is read by the JVM from the environment; this script never prints it.
#
# Reports: docs/ai/evals/<mode>/ (index.md, index.html, <feature>.md, summary.json).
# Exit code: 0 when every feature clears its gate, non-zero otherwise.
source "$(dirname "$0")/../lib.sh"

MODE=mock
REPS=1
FEATURES=""
JUDGE=false
YES=false
ALLOW_CI=false
MODEL="${TMS_AI_EVALS_MODEL:-claude-opus-5-5}"
OUT=""

usage() {
  sed -n '2,17p' "$0" | sed 's/^# \{0,1\}//'
  exit "${1:-0}"
}

while [ $# -gt 0 ]; do
  case "$1" in
    --live) MODE=live ;;
    --mock) MODE=mock ;;
    --reps) REPS="$2"; shift ;;
    --features) FEATURES="$2"; shift ;;
    --judge) JUDGE=true ;;
    --yes|-y) YES=true ;;
    --allow-ci) ALLOW_CI=true ;;
    --model) MODEL="$2"; shift ;;
    --out) OUT="$2"; shift ;;
    -h|--help) usage 0 ;;
    *) warn "unknown option: $1"; usage 2 ;;
  esac
  shift
done

case "$REPS" in ''|*[!0-9]*) fail "--reps needs a positive number" ;; esac

require_java
cd "$BACKEND_DIR"

# Maven offline when the local repository already has everything (faster, no network); online otherwise.
MVN_OFFLINE=""
if ./mvnw -q -o -DskipTests validate >/dev/null 2>&1; then MVN_OFFLINE="-o"; fi

run_suite() {
  local mode="$1"; shift
  local args=(-B $MVN_OFFLINE test -Dtest=AiEvalSuite -Dsurefire.failIfNoSpecifiedTests=false
              -Dtms.test.excludedGroups=none -Dgroups=ai-eval -Dtms.ai.evals.mode="$mode"
              -Dtms.ai.evals.model="$MODEL")
  [ -n "$FEATURES" ] && args+=(-Dtms.ai.evals.features="$FEATURES")
  [ -n "$OUT" ] && args+=(-Dtms.ai.evals.out="$OUT")
  ./mvnw "${args[@]}" "$@"
}

if [ "$MODE" = mock ]; then
  log "AI evals, mock mode (recorded answers, no network call to any model)"
  set +e
  run_suite mock
  status=$?
  set -e
  log "reports: ${OUT:-$REPO_ROOT/docs/ai/evals}/mock/index.md (and index.html)"
  if [ -f target/ai-evals/live-estimate.txt ]; then
    log "a live run of the same cases would cost about:"
    cat target/ai-evals/live-estimate.txt
  fi
  exit $status
fi

# --- live ------------------------------------------------------------------------------------------------
if [ -n "${CI:-}" ] && [ "$ALLOW_CI" != true ]; then
  fail "live AI evals do not run in CI (CI is set). Pass --allow-ci only if this pipeline is meant to spend money."
fi
if [ -z "${ANTHROPIC_API_KEY:-}" ] && [ -z "${TMS_AI_ANTHROPIC_API_KEY:-}" ]; then
  fail "live AI evals need ANTHROPIC_API_KEY (or TMS_AI_ANTHROPIC_API_KEY) in the environment."
fi

log "estimating the cost first (mock run, offline)"
rm -f target/ai-evals/live-estimate.txt
set +e
run_suite mock -q >/dev/null 2>&1
set -e
[ -f target/ai-evals/live-estimate.txt ] || fail "could not compute the estimate: run the mock mode first and fix it"
echo
log "LIVE AI eval: model $MODEL, reps $REPS${FEATURES:+, features $FEATURES}, LLM judge: $JUDGE"
cat target/ai-evals/live-estimate.txt
if [ "$REPS" -gt 1 ]; then
  echo "x $REPS reps."
fi
if [ "$JUDGE" = true ]; then
  echo "Plus the LLM judge (claude-sonnet-5-5 by default) on every piece of prose: roughly +30 % on top."
fi
echo
if [ "$YES" != true ]; then
  printf 'Proceed and spend this on the Anthropic API? [y/N] '
  read -r answer
  case "$answer" in y|Y|yes|YES) : ;; *) fail "cancelled; nothing was sent" ;; esac
fi

log "running the live AI evals"
set +e
run_suite live -Dtms.ai.evals.live-confirmed=true -Dtms.ai.evals.reps="$REPS" -Dtms.ai.evals.judge="$JUDGE" \
  -Dtms.ai.evals.allow-ci="$ALLOW_CI"
status=$?
set -e
log "reports: ${OUT:-$REPO_ROOT/docs/ai/evals}/live/index.md (and index.html) - measured tokens, cost and latency"
exit $status
