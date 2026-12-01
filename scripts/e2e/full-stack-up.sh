#!/usr/bin/env bash
# The full stack for the critical E2E suite (frontend/tms-web/e2e/critical), on THIS machine only:
#   a Supabase stack of its own (project `tms-vn-e2e`, ports 573xx)  ->  backend (profiles local,demo, AI OFF,
#   no external provider)  ->  the built frontend served by `vite preview`  ->  the «Grupo Valle Norte» seed.
#
# It is scripts/demo/valle-norte-up.sh with an isolated home, isolated ports and a reset every time, so two
# runs start from the same database. It never touches another project's Supabase (it has its own project_id
# and ports) and never reads a .env file.
#
#   scripts/e2e/full-stack-up.sh            # reset + start + seed (about 4 min the first time)
#   scripts/e2e/full-stack-up.sh --no-reset # keep the current data (faster; tests that write may then see
#                                           # what an earlier run left behind)
#   scripts/e2e/full-stack-down.sh          # stop it all (and remove this project's volumes)
#
# Then, from frontend/tms-web:   source "$HOME/.cache/tms-e2e/e2e.env" && npm run e2e:critical
#
# Environment (all optional):
#   E2E_HOME            logs, local-only secrets, the Supabase workdir copy (default ~/.cache/tms-e2e)
#   E2E_SUPABASE_PREFIX the first three digits of the Supabase ports (default 573 -> 57321 API, 57322 DB...)
#   E2E_SUPABASE_PROJECT_ID  default tms-vn-e2e
#   E2E_API_PORT        backend port (default 18181)       E2E_WEB_PORT  frontend port (default 4193)
#   VN_ANCHOR / VN_DEMO_AT  as in valle-norte-up.sh (default: today in Lima, and NOW, so T3 is already late)

source "$(dirname "$0")/../lib.sh"

E2E_HOME="${E2E_HOME:-${XDG_CACHE_HOME:-$HOME/.cache}/tms-e2e}"
PREFIX="${E2E_SUPABASE_PREFIX:-573}"
PROJECT_ID="${E2E_SUPABASE_PROJECT_ID:-tms-vn-e2e}"
API_PORT="${E2E_API_PORT:-18181}"
# Not 4190: browsers and Node refuse it (fetch "bad port" list, ManageSieve) with ERR_UNSAFE_PORT.
WEB_PORT="${E2E_WEB_PORT:-4193}"
WORKDIR="$E2E_HOME/supabase-workdir"

case "$PREFIX" in [0-9][0-9][0-9]) : ;; *) fail "E2E_SUPABASE_PREFIX must be three digits" ;; esac
case "$PREFIX" in 543) fail "543xx are the repository's default ports: pick another prefix" ;; esac

mkdir -p "$WORKDIR/supabase"
chmod 700 "$E2E_HOME"

# 1. A Supabase workdir of its own: the repository's config with another project_id and other ports, and
#    the site URL of the E2E frontend. Rewritten every time, so a change to supabase/config.toml is picked up.
sed -e "s/^project_id = .*/project_id = \"$PROJECT_ID\"/" \
    -e "s/= 543\\([0-9][0-9]\\)\$/= ${PREFIX}\\1/" \
    -e "s/^inspector_port = .*/inspector_port = ${PREFIX}83/" \
    -e "s#http://localhost:5173#http://localhost:$WEB_PORT#g" \
    "$REPO_ROOT/supabase/config.toml" > "$WORKDIR/supabase/config.toml"
grep -q "port = ${PREFIX}21" "$WORKDIR/supabase/config.toml" || fail "could not rewrite the Supabase ports"

command -v supabase >/dev/null || fail "the Supabase CLI is not installed"
docker info >/dev/null 2>&1 || fail "the Docker daemon is not running: start Docker Desktop"
if ! supabase status --workdir "$WORKDIR" >/dev/null 2>&1; then
  log "starting Supabase '$PROJECT_ID' on ports ${PREFIX}2x (auth, database, gateway only)"
  # Only what the suite uses: Postgres, Auth and the Kong gateway in front of Auth (+ PostgREST, which Kong
  # expects). Studio, storage, realtime, logs... stay off: faster, and less to collide with.
  supabase start --workdir "$WORKDIR" \
    -x studio,imgproxy,vector,logflare,edge-runtime,realtime,storage-api,postgres-meta,supavisor,mailpit \
    || fail "supabase start failed (ports ${PREFIX}2x taken? set E2E_SUPABASE_PREFIX)"
fi

# 2. Everything else is the demo launcher, pointed at this home, these ports, the built bundle, AI off.
#    ANTHROPIC_API_KEY is removed from the environment so no test can reach the real Anthropic API, and
#    routing/geocoding stay on their local implementations (no external provider).
#    The public endpoints' PER-ADDRESS brakes are raised: in production each customer has an address of their
#    own, here every browser and every API call of every run is 127.0.0.1, and five wrong widget lookups in
#    ten minutes (two and a half runs) or thirty public reads in a minute would refuse the next test. The
#    per-order widget lock, the per-link and per-widget-key limits keep their defaults.
# The late trip (T3) is late from the moment the seed ends, not an hour later as in a live demo: the suite
# runs right away.
DEMO_AT="${VN_DEMO_AT:-$(TZ=America/Lima date +%H:%M)}"
MODE="reset"
[ "${1:-}" = "--no-reset" ] && MODE=""
env -u ANTHROPIC_API_KEY -u DEMO_PASSWORD \
    TMS_AI_ENABLED=false TMS_ROUTING_PROVIDER=GEODESIC TMS_GEOCODING_PROVIDER=NONE \
    TMS_TRACKING_WIDGET_MISSES_PER_TEN_MINUTES=200 TMS_TRACKING_LINK_MISSES_PER_TEN_MINUTES=200 \
    TMS_TRACKING_WIDGET_LOOKUPS_PER_MINUTE=600 TMS_TRACKING_LINK_RATE_PER_MINUTE=600 \
    VN_HOME="$E2E_HOME" SUPABASE_WORKDIR="$WORKDIR" TMS_API_PORT="$API_PORT" VN_FRONTEND_PORT="$WEB_PORT" \
    VN_FRONTEND_MODE=preview VN_REBUILD_BACKEND=1 VN_DEMO_AT="$DEMO_AT" \
    "$REPO_ROOT/scripts/demo/valle-norte-up.sh" $MODE 2>&1 | tee "$E2E_HOME/up.log"
[ "${PIPESTATUS[0]}" = "0" ] || fail "the stack did not come up - see $E2E_HOME/up.log"

# 3. What the Playwright suite needs, as environment variables. The password stays in its file (0600); the
#    anon key is the local stack's public key.
ANON_KEY="$(supabase status -o env --workdir "$WORKDIR" 2>/dev/null | sed -n 's/^ANON_KEY="\{0,1\}\([^"]*\)"\{0,1\}$/\1/p')"
SB_URL="$(supabase status -o env --workdir "$WORKDIR" 2>/dev/null | sed -n 's/^API_URL="\{0,1\}\([^"]*\)"\{0,1\}$/\1/p')"
DB_URL="$(supabase status -o env --workdir "$WORKDIR" 2>/dev/null | sed -n 's/^DB_URL="\{0,1\}\([^"]*\)"\{0,1\}$/\1/p')"
(umask 077; cat > "$E2E_HOME/e2e.env" <<EOF
export E2E_BASE_URL="http://localhost:$WEB_PORT"
export E2E_API_URL="http://localhost:$API_PORT/api/v1"
export E2E_SUPABASE_URL="$SB_URL"
export E2E_SUPABASE_ANON_KEY="$ANON_KEY"
export E2E_DB_URL="$DB_URL"
export E2E_PASSWORD_FILE="$E2E_HOME/demo-password"
EOF
)
log "E2E stack ready. From frontend/tms-web:  source $E2E_HOME/e2e.env && npm run e2e:critical"
