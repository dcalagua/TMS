#!/usr/bin/env bash
# Grupo Valle Norte (FICTITIOUS prospect) - the whole demo on THIS machine:
#   local Supabase  ->  backend (profiles local,demo, position simulator ON)  ->  frontend  ->  seeder.
#
# LOCAL ONLY. Nothing here can reach QAS: the backend runs the `local` profile, whose
# LocalProfileDatabaseGuard refuses a database that is not on this machine, and the seeder refuses any
# non-local URL. No .env file is read. Secrets that exist only for this machine (the webhook/GPS
# encryption key, the demo password) are generated and kept under $VN_HOME (outside the repository).
#
#   scripts/demo/valle-norte-up.sh                    # start everything and seed (anchor = today in Lima)
#   VN_ANCHOR=2026-12-01 VN_DEMO_AT=10:00 scripts/demo/valle-norte-up.sh
#   scripts/demo/valle-norte-up.sh --no-seed          # just start the stack
#   scripts/demo/valle-norte-up.sh stop               # stop backend and frontend (Supabase keeps running)
#   scripts/demo/valle-norte-up.sh reset              # DROP SCHEMA tms of the LOCAL database, restart, seed
#
# Environment (all optional):
#   SUPABASE_WORKDIR   a Supabase workdir other than the repository's (e.g. a copy of supabase/config.toml
#                      with other ports, when 54321/54322 are taken by another project)
#   TMS_API_PORT       backend port (8080)        VN_FRONTEND_PORT  frontend port (5173)
#   VN_ANCHOR          the demo day (YYYY-MM-DD)  VN_DEMO_AT        Lima time the demo starts (HH:MM)
#   DEMO_PASSWORD      the password of the demo accounts (default: generated once, kept in $VN_HOME)
#   ANTHROPIC_API_KEY  if set in YOUR shell, the AI features are switched on (TMS_AI_ENABLED=true)
#   VN_HOME            where logs and local-only secrets live (default ~/.cache/tms-valle-norte)
#   VN_FRONTEND_MODE   dev (default: `vite` dev server) or preview (build the bundle, serve it with `vite preview`)
#   VN_REBUILD_BACKEND 1 rebuilds the backend jar when a source file is newer than it (the E2E launcher sets it)

source "$(dirname "$0")/../lib.sh"

VN_HOME="${VN_HOME:-${XDG_CACHE_HOME:-$HOME/.cache}/tms-valle-norte}"
API_PORT="${TMS_API_PORT:-8080}"
WEB_PORT="${VN_FRONTEND_PORT:-5173}"
WORKDIR="${SUPABASE_WORKDIR:-$REPO_ROOT}"
mkdir -p "$VN_HOME/evidence"
chmod 700 "$VN_HOME"

# A process and everything it started: `npm run dev` runs vite as a child, and /usr/bin/java on macOS can be
# a launcher whose JDK java is a child too.
kill_tree() {
  local child
  for child in $(pgrep -P "$1" 2>/dev/null || true); do kill_tree "$child"; done
  kill "$1" 2>/dev/null || true
}

stop_apps() {
  for name in backend frontend; do
    if [ -f "$VN_HOME/$name.pid" ] && kill -0 "$(cat "$VN_HOME/$name.pid")" 2>/dev/null; then
      log "stopping $name"
      kill_tree "$(cat "$VN_HOME/$name.pid")"
    fi
    rm -f "$VN_HOME/$name.pid"
  done
}

status_env() {
  supabase status -o env --workdir "$WORKDIR" 2>/dev/null | sed -n "s/^$1=\"\{0,1\}\([^\"]*\)\"\{0,1\}$/\1/p"
}

case "${1:-}" in
  stop) stop_apps; exit 0 ;;
esac

command -v docker >/dev/null || fail "docker not found"
docker info >/dev/null 2>&1 || fail "the Docker daemon is not running: start Docker Desktop"
command -v supabase >/dev/null || fail "the Supabase CLI is not installed"
command -v psql >/dev/null || fail "psql is not installed (brew install libpq)"
command -v python3 >/dev/null || fail "python3 is not installed"
require_java
require_node

# 1. Supabase (local) ---------------------------------------------------------------------------------
if ! supabase status --workdir "$WORKDIR" >/dev/null 2>&1; then
  log "starting the local Supabase stack ($WORKDIR)"
  supabase start --workdir "$WORKDIR" || fail "supabase start failed - if a port is taken by another project, \
use SUPABASE_WORKDIR with a copy of supabase/config.toml on other ports"
fi
API_URL="$(status_env API_URL)"
DB_URL="$(status_env DB_URL)"
ANON_KEY="$(status_env ANON_KEY)"
case "$API_URL$DB_URL" in
  *127.0.0.1*|*localhost*) : ;;
  *) fail "the Supabase stack is not local - refusing" ;;
esac
# postgresql://user:pass@host:port/db -> jdbc:postgresql://host:port/db
DB_HOSTPATH="${DB_URL#*@}"
DB_USER="$(printf '%s' "${DB_URL#postgresql://}" | cut -d: -f1)"
DB_PASS="$(printf '%s' "${DB_URL#postgresql://}" | cut -d: -f2 | cut -d@ -f1)"

# Local-only secrets, generated once.
[ -f "$VN_HOME/webhook.key" ] || (umask 077; openssl rand -hex 32 > "$VN_HOME/webhook.key")
if [ -z "${DEMO_PASSWORD:-}" ]; then
  [ -f "$VN_HOME/demo-password" ] || (umask 077; printf 'Vn-%s' "$(openssl rand -hex 8)" > "$VN_HOME/demo-password")
  DEMO_PASSWORD="$(cat "$VN_HOME/demo-password")"
fi
export DEMO_PASSWORD

if [ "${1:-}" = "reset" ]; then
  stop_apps
  log "dropping schema tms of the LOCAL database (Flyway rebuilds it on start)"
  psql "$DB_URL" -X -q -c "DROP SCHEMA IF EXISTS tms CASCADE"
fi

# 2. Backend ------------------------------------------------------------------------------------------
stop_apps
JAR="$(ls "$BACKEND_DIR"/target/tms-api-*.jar 2>/dev/null | head -1 || true)"
if [ -n "$JAR" ] && [ "${VN_REBUILD_BACKEND:-0}" = "1" ] \
   && [ -n "$(find "$BACKEND_DIR/src/main" "$BACKEND_DIR/pom.xml" -newer "$JAR" -type f 2>/dev/null | head -1)" ]; then
  log "backend sources are newer than $JAR: rebuilding"
  JAR=""
fi
if [ -z "$JAR" ]; then
  log "building the backend (./mvnw package, tests skipped)"
  (cd "$BACKEND_DIR" && ./mvnw -q -DskipTests package)
  JAR="$(ls "$BACKEND_DIR"/target/tms-api-*.jar | head -1)"
fi
AI_FLAGS=""
if [ -n "${ANTHROPIC_API_KEY:-}" ]; then AI_FLAGS="TMS_AI_ENABLED=true"; fi
log "starting the backend on :$API_PORT (profiles local,demo; position simulator ON)"
# -Duser.timezone=UTC: the backend stores LocalTime windows through hibernate.jdbc.time_zone=UTC; on a JVM
# whose zone is not UTC (a laptop in Lima) those times would be shifted on write. Production runs in UTC.
env TMS_API_PORT="$API_PORT" \
    TMS_DB_URL="jdbc:postgresql://$DB_HOSTPATH" TMS_DB_USERNAME="$DB_USER" TMS_DB_PASSWORD="$DB_PASS" \
    TMS_SUPABASE_JWT_ISSUER_URI="$API_URL/auth/v1" TMS_SUPABASE_JWKS_URI="$API_URL/auth/v1/.well-known/jwks.json" \
    TMS_CORS_ALLOWED_ORIGINS="http://localhost:$WEB_PORT" \
    TMS_PUBLIC_BASE_URL="http://localhost:$WEB_PORT" \
    TMS_DEMO_POSITION_SIMULATOR_ENABLED=true \
    TMS_WEBHOOK_SECRET_KEY="$(cat "$VN_HOME/webhook.key")" \
    TMS_EVIDENCE_STORAGE_MODE=LOCAL TMS_EVIDENCE_STORAGE_ROOT="$VN_HOME/evidence" \
    $AI_FLAGS \
    nohup java -Duser.timezone=UTC -jar "$JAR" --spring.profiles.active=local,demo \
    > "$VN_HOME/backend.log" 2>&1 < /dev/null &
echo $! > "$VN_HOME/backend.pid"
for _ in $(seq 1 90); do
  if grep -q "Started TmsApiApplication" "$VN_HOME/backend.log" 2>/dev/null; then break; fi
  if grep -q -E "APPLICATION FAILED|Application run failed" "$VN_HOME/backend.log" 2>/dev/null; then
    fail "the backend did not start - see $VN_HOME/backend.log"
  fi
  sleep 2
done
grep -q "Started TmsApiApplication" "$VN_HOME/backend.log" || fail "the backend did not start in 3 min - see $VN_HOME/backend.log"

# 3. Frontend -----------------------------------------------------------------------------------------
ensure_frontend_deps
if [ "${VN_FRONTEND_MODE:-dev}" = "preview" ]; then
  # The built bundle, as deployed (the E2E suite uses this): VITE_* are baked in at build time, so it is
  # rebuilt on every start into $VN_HOME/web-dist (never the repository's dist/).
  log "building the frontend bundle into $VN_HOME/web-dist"
  (cd "$FRONTEND_DIR" && VITE_API_BASE_URL="http://localhost:$API_PORT/api/v1" VITE_SUPABASE_URL="$API_URL" \
     VITE_SUPABASE_ANON_KEY="$ANON_KEY" npx vite build --outDir "$VN_HOME/web-dist" --emptyOutDir \
     > "$VN_HOME/frontend-build.log" 2>&1) || fail "the frontend build failed - see $VN_HOME/frontend-build.log"
  log "serving the frontend bundle on :$WEB_PORT (vite preview)"
  (cd "$FRONTEND_DIR" && exec nohup npx vite preview --outDir "$VN_HOME/web-dist" --port "$WEB_PORT" --strictPort) \
     > "$VN_HOME/frontend.log" 2>&1 < /dev/null &
  echo $! > "$VN_HOME/frontend.pid"
else
  log "starting the frontend on :$WEB_PORT"
  # The redirections go on the subshell, not only on npm: otherwise the subshell keeps this script's stdout
  # open and a caller piping it (`| tee`) never sees it end.
  (cd "$FRONTEND_DIR" && VITE_API_BASE_URL="http://localhost:$API_PORT/api/v1" VITE_SUPABASE_URL="$API_URL" \
     VITE_SUPABASE_ANON_KEY="$ANON_KEY" exec nohup npm run dev -- --port "$WEB_PORT" --strictPort) \
     > "$VN_HOME/frontend.log" 2>&1 < /dev/null &
  echo $! > "$VN_HOME/frontend.pid"
fi

# 4. Seeder -------------------------------------------------------------------------------------------
if [ "${1:-}" != "--no-seed" ]; then
  log "seeding Grupo Valle Norte"
  ARGS=(--workdir "$WORKDIR" --api "http://localhost:$API_PORT" --web "http://localhost:$WEB_PORT")
  [ -n "${VN_ANCHOR:-}" ] && ARGS+=(--anchor "$VN_ANCHOR")
  [ -n "${VN_DEMO_AT:-}" ] && ARGS+=(--demo-at "$VN_DEMO_AT")
  python3 "$REPO_ROOT/scripts/demo/valle_norte_demo.py" "${ARGS[@]}"
fi

log "listo: frontend http://localhost:$WEB_PORT · API http://localhost:$API_PORT · logs en $VN_HOME"
log "contraseña de las cuentas demo (sólo local): guardada en $VN_HOME/demo-password (o la de DEMO_PASSWORD)"
