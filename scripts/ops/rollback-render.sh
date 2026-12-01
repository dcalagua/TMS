#!/usr/bin/env bash
# Roll a Render service back to an earlier deploy - the CODE rollback of docs/operations/ROLLBACK.md.
# The schema is never rolled back: Flyway is forward-only (ROLLBACK.md section 3).
#
# Dry-run by default: lists the service's recent deploys, says which one it would roll back to and
# which migrations that older build does not know about, and stops. --execute performs the rollback
# through the Render API (POST /v1/services/{id}/rollback), the same action as the dashboard's
# "Rollback" button on a deploy.
#
# USAGE
#   RENDER_API_KEY=... scripts/ops/rollback-render.sh --service <srv-id> [--to <deploy-id|commit>] [--execute]
#
#   --service   the Render service id (srv-...), from the dashboard URL of tms-api / tms-api-prd
#   --to        the deploy to return to: a deploy id (dep-...) or the start of a commit sha.
#               Default: the newest LIVE-able deploy before the current one
#   --execute   actually roll back. Without it nothing changes
#
#   RENDER_API_KEY  a Render API key (Account settings -> API keys). Read from the environment only,
#                   never printed. Never commit it.
#
# NOT RUN AGAINST RENDER from this repository: no API key exists here. The request shapes follow
# Render's public API reference (list deploys, roll back deploy); --execute was never exercised.
#
# EXIT 0 done (or dry-run printed) . 1 refused or the API failed . 2 usage
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
API="${RENDER_API_URL:-https://api.render.com/v1}"
SERVICE=""; TARGET=""; EXECUTE=0

while [ $# -gt 0 ]; do
  case "$1" in
    --service) SERVICE="${2:-}"; shift 2 ;;
    --to) TARGET="${2:-}"; shift 2 ;;
    --execute) EXECUTE=1; shift ;;
    -h|--help) sed -n '2,24p' "$0"; exit 0 ;;
    *) printf 'unknown argument: %s\n' "$1" >&2; exit 2 ;;
  esac
done
[ -n "$SERVICE" ] || { echo "--service is required" >&2; exit 2; }
[ -n "${RENDER_API_KEY:-}" ] || { echo "RENDER_API_KEY is not set" >&2; exit 2; }
command -v python3 >/dev/null 2>&1 || { echo "python3 is required" >&2; exit 2; }

render() { # <method> <path> [json body]
  local args=(-sS -f -X "$1" -H "Accept: application/json" -H "Authorization: Bearer $RENDER_API_KEY")
  [ $# -ge 3 ] && args+=(-H "Content-Type: application/json" --data "$3")
  curl "${args[@]}" "$API$2"
}

DEPLOYS="$(render GET "/services/$SERVICE/deploys?limit=20")" || { echo "could not list deploys" >&2; exit 1; }

# Prints: current_id current_commit target_id target_commit, then the table.
PLAN="$(printf '%s' "$DEPLOYS" | python3 -I -c '
import json, sys
target = sys.argv[1]
rows = [r.get("deploy", r) for r in json.load(sys.stdin)]
def commit(d): return (d.get("commit") or {}).get("id", "")[:12]
live = [d for d in rows if d.get("status") == "live"]
current = live[0] if live else rows[0]
candidates = [d for d in rows if d is not current and d.get("status") in ("live", "deactivated")]
if target:
    pick = [d for d in rows if d.get("id") == target or commit(d).startswith(target[:12])]
else:
    pick = candidates[:1]
if not pick:
    print("NONE", file=sys.stderr); sys.exit(3)
t = pick[0]
print(current.get("id"), commit(current), t.get("id"), commit(t))
for d in rows:
    mark = "<- current" if d is current else ("<- target" if d is t else "")
    msg = ((d.get("commit") or {}).get("message") or "").splitlines()[0][:60] if d.get("commit") else ""
    print("  %-26s %-12s %-14s %-22s %s %s" % (d.get("id"), commit(d), d.get("status"), (d.get("finishedAt") or "")[:19], msg, mark))
' "$TARGET")" || { echo "no deploy matches '${TARGET:-<previous>}'" >&2; exit 1; }

read -r CURRENT_ID CURRENT_COMMIT TARGET_ID TARGET_COMMIT <<<"$(printf '%s\n' "$PLAN" | head -1)"
printf 'Recent deploys of %s:\n%s\n\n' "$SERVICE" "$(printf '%s\n' "$PLAN" | tail -n +2)"
printf 'current: %s (%s)\ntarget:  %s (%s)\n\n' "$CURRENT_ID" "$CURRENT_COMMIT" "$TARGET_ID" "$TARGET_COMMIT"

# What the older build will meet: migrations applied by the current build that it does not have.
# Flyway ignores "future" migrations by default, so it starts; whether its CODE tolerates them is the
# question ROLLBACK.md section 2 asks you to answer before pressing the button.
if git -C "$REPO_ROOT" cat-file -e "$TARGET_COMMIT^{commit}" 2>/dev/null && git -C "$REPO_ROOT" cat-file -e "$CURRENT_COMMIT^{commit}" 2>/dev/null; then
  NEWER="$(git -C "$REPO_ROOT" diff --name-only --diff-filter=A "$TARGET_COMMIT" "$CURRENT_COMMIT" -- backend/tms-api/src/main/resources/db/migration || true)"
  if [ -n "$NEWER" ]; then
    printf 'Migrations the target build does NOT know (they stay applied - schema is forward-only):\n'
    printf '%s\n' "$NEWER" | sed 's#.*/#  #'
    printf 'Check each against ROLLBACK.md section 2 (additive? defaults on new NOT NULL columns?).\n\n'
  else
    printf 'No migration was added between the two commits: a pure code rollback.\n\n'
  fi
else
  printf '[warn] one of the commits is not in this clone (git fetch first): migrations between them NOT checked.\n\n'
fi

if [ "$EXECUTE" != 1 ]; then
  echo "Dry run. Re-run with --execute to roll $SERVICE back to $TARGET_ID."
  exit 0
fi

render POST "/services/$SERVICE/rollback" "{\"deployId\":\"$TARGET_ID\"}" >/dev/null \
  || { echo "the rollback request failed" >&2; exit 1; }
echo "Rollback to $TARGET_ID requested. Now:"
echo "  1. watch the deploy in Render until it is live (readiness gates it)"
echo "  2. scripts/ops/verify-deployment.sh --api <host> --web <host> --commit $TARGET_COMMIT"
echo "  3. check the service's Auto-Deploy setting: the next push to the branch would redeploy the bad commit"
