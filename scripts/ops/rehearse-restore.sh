#!/usr/bin/env bash
# Restore rehearsal: backup -> restore into a NEW cluster -> verify -> boot the real backend on it ->
# take the database away -> give it back. Entirely on disposable local Docker containers; it reads no
# .env, needs no credential and touches no shared database.
#
# WHAT IT PROVES, step by step (and times)
#   1. source   postgis/postgis:17-3.5 shaped like Supabase: a NON-superuser connection role
#               (tms_owner: CREATEROLE, CREATEDB), PostGIS created by the superuser. The backend jar,
#               profile prod, migrates it V1..V<latest> exactly as a deploy does.
#   2. seed     supabase/seeds/local_dev_seed.sql + demo_master_data.sql + demo_volume.sql, then
#               --orders synthetic transport orders (default 20000).
#   3. backup   scripts/ops/backup-db.sh (pg_dump -Fc -n tms + fingerprint + roles.sql + manifest).
#   4. broken   restore into a second cluster WITHOUT roles.sql: verify-restore.sh must FAIL.
#   5. restore  roles.sql first, then pg_restore -j 4: verify-restore.sh --baseline must PASS.
#   6. boot     the backend on the restored database: Flyway validates and migrates nothing, the role
#               check logs "'tms_app' can be entered", liveness/readiness UP, /actuator/prometheus
#               answers with the token and 404 without, JSON logs (TMS_LOG_FORMAT=ecs).
#   7. outage   the target database is stopped: readiness must go DOWN (503) and liveness stay UP;
#               started again: readiness must come back UP with no restart of the backend.
#
# USAGE
#   scripts/ops/rehearse-restore.sh [--orders N] [--jar <path>] [--results <file>] [--keep]
#
#   --orders   synthetic transport orders to add on top of the demo seeds (default 20000)
#   --jar      the backend jar (default: backend/tms-api/target/tms-api-*.jar, built with
#              ./mvnw -DskipTests package when absent)
#   --results  also write the timing table to this file
#   --keep     leave the containers running (names printed) instead of removing them
#
# REQUIRES docker, curl, java 21, python3. Uses ~1.5 GB of RAM for two PostgreSQL containers + the JVM.
# The containers are named tms-rehearsal-{src,dst}-<pid> and removed on exit (unless --keep).
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SEEDS="$REPO_ROOT/supabase/seeds"
IMAGE="${TMS_REHEARSAL_IMAGE:-postgis/postgis:17-3.5}"
# postgis/postgis publishes amd64 only: on Apple Silicon it runs emulated (slower; the summary says so).
PLATFORM="${TMS_REHEARSAL_PLATFORM:-linux/amd64}"
ORDERS=20000
JAR=""
RESULTS=""
KEEP=0

while [ $# -gt 0 ]; do
  case "$1" in
    --orders) ORDERS="${2:-}"; shift 2 ;;
    --jar) JAR="${2:-}"; shift 2 ;;
    --results) RESULTS="${2:-}"; shift 2 ;;
    --keep) KEEP=1; shift ;;
    -h|--help) sed -n '2,32p' "$0"; exit 0 ;;
    *) printf 'unknown argument: %s\n' "$1" >&2; exit 2 ;;
  esac
done

log()  { printf '\033[1;34m==>\033[0m %s\n' "$*"; }
ok()   { printf '\033[1;32m[ ok ]\033[0m %s\n' "$*"; }
die()  { printf '\033[1;31m[fail]\033[0m %s\n' "$*" >&2; exit 1; }

for tool in docker curl java python3; do command -v "$tool" >/dev/null 2>&1 || die "$tool is required"; done
docker info >/dev/null 2>&1 || die "no Docker daemon"

SRC="tms-rehearsal-src-$$"
DST="tms-rehearsal-dst-$$"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/tms-rehearsal.XXXXXX")"
APP_PID=""
TIMINGS=()

cleanup() {
  [ -n "$APP_PID" ] && kill "$APP_PID" 2>/dev/null && wait "$APP_PID" 2>/dev/null
  if [ "$KEEP" = 1 ]; then
    log "kept: containers $SRC $DST, work dir $WORK"
  else
    docker rm -f "$SRC" "$DST" >/dev/null 2>&1 || true
    rm -rf "$WORK"
  fi
}
trap cleanup EXIT

timed() { TIMINGS+=("$(printf '%-58s %8s' "$1" "$2")"); }
free_port() { python3 -c 'import socket; s=socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1]); s.close()'; }
secret() { python3 -c 'import secrets; print(secrets.token_hex(24))'; }

# Local-only, generated per run, never printed. They protect nothing but two throwaway containers.
SUPER_PW="$(secret)"
OWNER_PW="$(secret)"
SCRAPE_TOKEN="$(secret)"

# --------------------------------------------------------------------------------------------
# helpers
# --------------------------------------------------------------------------------------------
start_cluster() { # <name> <host port>
  docker run -d --platform "$PLATFORM" --name "$1" -e POSTGRES_PASSWORD="$SUPER_PW" -p "127.0.0.1:$2:5432" "$IMAGE" >/dev/null
  wait_cluster "$1"
}

wait_cluster() { # TCP inside the container: the image's init phase listens on the socket only
  local tries=0
  until docker exec "$1" pg_isready -h 127.0.0.1 -U postgres -q 2>/dev/null; do
    tries=$((tries + 1)); [ "$tries" -gt 120 ] && die "cluster $1 did not come up"
    sleep 1
  done
}

provision() { # <container> <database>: the Supabase-like shape, as the superuser
  docker exec -i "$1" psql -X -q -v ON_ERROR_STOP=1 -U postgres -d postgres >/dev/null <<SQL
DO \$\$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'tms_owner') THEN
    CREATE ROLE tms_owner LOGIN NOSUPERUSER NOBYPASSRLS CREATEROLE CREATEDB PASSWORD '$OWNER_PW';
  END IF;
END \$\$;
CREATE DATABASE "$2" OWNER tms_owner;
\c "$2"
CREATE EXTENSION postgis WITH SCHEMA public;
SQL
}

owner_psql() { # <container> <database> [psql args...] : as tms_owner over the socket
  local container="$1" database="$2"; shift 2
  docker exec -i "$container" psql -X -q -v ON_ERROR_STOP=1 -U tms_owner -d "$database" "$@"
}

start_backend() { # <host port of the database> <database> <log file>
  APP_PORT="$(free_port)"
  SPRING_PROFILES_ACTIVE=prod \
  TMS_DB_URL="jdbc:postgresql://127.0.0.1:$1/$2" TMS_DB_USERNAME=tms_owner TMS_DB_PASSWORD="$OWNER_PW" \
  TMS_DB_POOL_MAX=5 TMS_DB_POOL_MIN=1 \
  TMS_SUPABASE_JWT_ISSUER_URI="https://rehearsal.invalid/auth/v1" \
  TMS_SUPABASE_JWKS_URI="https://rehearsal.invalid/auth/v1/.well-known/jwks.json" \
  TMS_CORS_ALLOWED_ORIGINS="https://web.rehearsal.invalid" \
  TMS_ENVIRONMENT=rehearsal TMS_LOG_FORMAT=ecs TMS_METRICS_SCRAPE_TOKEN="$SCRAPE_TOKEN" \
  TMS_OBSERVABILITY_GAUGES_INITIAL_DELAY=2s TMS_OBSERVABILITY_GAUGES_INTERVAL=5s \
  TMS_RELEASE_COMMIT="$(git -C "$REPO_ROOT" rev-parse HEAD)" \
    java -XX:+UseSerialGC -jar "$JAR" --server.port="$APP_PORT" > "$3" 2>&1 &
  APP_PID=$!
}

http_code() { curl -s -o /dev/null -w '%{http_code}' --max-time "${2:-10}" "$1" || true; }

wait_ready() { # <timeout seconds> -> echoes seconds taken
  local started=$SECONDS
  until [ "$(http_code "http://127.0.0.1:$APP_PORT/actuator/health/readiness" 5)" = "200" ]; do
    kill -0 "$APP_PID" 2>/dev/null || die "the backend exited before becoming ready (see its log)"
    [ $((SECONDS - started)) -gt "$1" ] && die "the backend was not ready after $1 s"
    sleep 1
  done
  echo $((SECONDS - started))
}

stop_backend() { kill "$APP_PID" 2>/dev/null || true; wait "$APP_PID" 2>/dev/null || true; APP_PID=""; }

# --------------------------------------------------------------------------------------------
# 0. the jar
# --------------------------------------------------------------------------------------------
find_jar() { find "$REPO_ROOT/backend/tms-api/target" -maxdepth 1 -name 'tms-api-*.jar' ! -name '*.original' 2>/dev/null | head -1; }
if [ -z "$JAR" ]; then
  JAR="$(find_jar)"
  if [ -z "$JAR" ]; then
    log "building the backend jar (-DskipTests)"
    (cd "$REPO_ROOT/backend/tms-api" && ./mvnw -B -q -ntp -DskipTests package)
    JAR="$(find_jar)"
  fi
fi
[ -r "$JAR" ] || die "no backend jar at $JAR"
log "jar: $JAR"
docker pull -q --platform "$PLATFORM" "$IMAGE" >/dev/null

# --------------------------------------------------------------------------------------------
# 1. source cluster, migrated by the backend itself
# --------------------------------------------------------------------------------------------
SRC_PORT="$(free_port)"
T=$SECONDS; start_cluster "$SRC" "$SRC_PORT"; provision "$SRC" tms
timed "source cluster up and provisioned" "$((SECONDS - T))s"

log "migrating the source with the backend (profile prod)"
T=$SECONDS; start_backend "$SRC_PORT" tms "$WORK/boot-source.log"; READY=$(wait_ready 300); stop_backend
grep -q "Successfully applied" "$WORK/boot-source.log" || die "Flyway applied nothing on the empty source"
LATEST="$(owner_psql "$SRC" tms -A -t -c "SELECT max(version::int) FROM tms.flyway_schema_history WHERE success")"
timed "flyway V1..V$LATEST on an empty database (boot to ready)" "${READY}s"
ok "source migrated to V$LATEST"

# --------------------------------------------------------------------------------------------
# 2. seed
# --------------------------------------------------------------------------------------------
log "seeding (demo seeds + $ORDERS synthetic orders)"
T=$SECONDS
for seed in local_dev_seed.sql demo_master_data.sql demo_volume.sql; do
  owner_psql "$SRC" tms < "$SEEDS/$seed" >/dev/null
done
owner_psql "$SRC" tms >/dev/null <<SQL
INSERT INTO tms.transport_order (company_id, order_number, origin_id, destination_id, service_date, declared_pallets)
SELECT c.id, 'RH-' || lpad(g::text, 7, '0'), o.id, d.id, date '2026-12-01' + (g % 60), (g % 12) + 1
  FROM generate_series(1, $ORDERS) AS g
 CROSS JOIN (SELECT id FROM tms.company WHERE code = 'DEMO-LIMA') AS c
 CROSS JOIN LATERAL (SELECT id FROM tms.location WHERE company_id = c.id ORDER BY code LIMIT 1) AS o
 CROSS JOIN LATERAL (SELECT id FROM tms.location WHERE company_id = c.id ORDER BY code
                      OFFSET 1 + (g % 40) LIMIT 1) AS d;
ANALYZE;
SQL
timed "seed: demo seeds + $ORDERS orders" "$((SECONDS - T))s"
DB_SIZE="$(owner_psql "$SRC" tms -A -t -c "SELECT pg_size_pretty(pg_database_size('tms'))")"
ok "source seeded ($DB_SIZE on disk)"

# --------------------------------------------------------------------------------------------
# 3. backup
# --------------------------------------------------------------------------------------------
log "backup (scripts/ops/backup-db.sh)"
T=$SECONDS
BACKUP="$(PG_CLIENT_PREFIX="docker exec -i $SRC" "$REPO_ROOT/scripts/ops/backup-db.sh" \
  --out "$WORK/backups" -- -U tms_owner -d tms 2>"$WORK/backup.log" | tail -1)" || { cat "$WORK/backup.log"; die "backup failed"; }
timed "backup: fingerprint + pg_dump -Fc -n tms + manifest" "$((SECONDS - T))s"
DUMP_BYTES="$(sed -n 's/^size_bytes=//p' "$BACKUP/manifest.txt")"
DUMP_SECONDS="$(sed -n 's/^dump_seconds=//p' "$BACKUP/manifest.txt")"
timed "  of which pg_dump alone" "${DUMP_SECONDS}s"
ok "backup: $(sed -n 's/^toc_entries=//p' "$BACKUP/manifest.txt") TOC entries, $DUMP_BYTES bytes"

# --------------------------------------------------------------------------------------------
# 4. the broken restore: a new cluster, roles.sql NOT applied
# --------------------------------------------------------------------------------------------
DST_PORT="$(free_port)"
T=$SECONDS; start_cluster "$DST" "$DST_PORT"
timed "target cluster up" "$((SECONDS - T))s"
docker cp "$BACKUP/tms.dump" "$DST:/tmp/tms.dump"

log "negative control: restore WITHOUT roles.sql must be refused by verify-restore.sh"
provision "$DST" tms_broken
docker exec "$DST" pg_restore -U tms_owner -d tms_broken -j 4 /tmp/tms.dump 2>"$WORK/restore-broken.err" || true
BROKEN_ERRORS="$(grep -c 'ERROR:' "$WORK/restore-broken.err" || true)"
if PG_CLIENT_PREFIX="docker exec -i $DST" "$REPO_ROOT/scripts/ops/verify-restore.sh" \
     --baseline "$BACKUP/source.fingerprint" -- -U tms_owner -d tms_broken >/dev/null 2>"$WORK/verify-broken.log"; then
  die "verify-restore.sh PASSED a restore without tms_app - the gate is broken"
fi
ok "negative control refused ($BROKEN_ERRORS restore errors; $(grep -c '\[fail\]' "$WORK/verify-broken.log") failed checks)"
docker exec "$DST" psql -X -q -U postgres -d postgres -c 'DROP DATABASE tms_broken' >/dev/null

# --------------------------------------------------------------------------------------------
# 5. the real restore: roles.sql first (BACKUP_AND_RESTORE.md section 5)
# --------------------------------------------------------------------------------------------
log "restore: roles.sql, then pg_restore -j 4"
provision "$DST" tms
T=$SECONDS
owner_psql "$DST" tms < "$BACKUP/roles.sql" >/dev/null
docker exec "$DST" pg_restore -U tms_owner -d tms -j 4 /tmp/tms.dump 2>"$WORK/restore.err" || true
RESTORE_SECONDS=$((SECONDS - T))
UNEXPECTED="$(grep 'ERROR:' "$WORK/restore.err" | grep -v 'must be owner of extension postgis' \
  | grep -v 'permission denied for table spatial_ref_sys' || true)"
[ -z "$UNEXPECTED" ] || { printf '%s\n' "$UNEXPECTED" >&2; die "pg_restore reported unexpected errors"; }
timed "restore: roles.sql + pg_restore -j 4" "${RESTORE_SECONDS}s"

T=$SECONDS
PG_CLIENT_PREFIX="docker exec -i $DST" "$REPO_ROOT/scripts/ops/verify-restore.sh" \
  --baseline "$BACKUP/source.fingerprint" -- -U tms_owner -d tms > "$WORK/target.fingerprint" 2>"$WORK/verify.log" \
  || { cat "$WORK/verify.log" >&2; die "verify-restore.sh refused the restore"; }
timed "verify-restore.sh --baseline (identical to the source)" "$((SECONDS - T))s"
ok "restore verified: $(grep -c '\[ ok \]' "$WORK/verify.log") checks passed, rows_total=$(sed -n 's/^rows_total=//p' "$WORK/target.fingerprint")"

# --------------------------------------------------------------------------------------------
# 6. the backend on the restored database
# --------------------------------------------------------------------------------------------
log "booting the backend on the restored database"
start_backend "$DST_PORT" tms "$WORK/boot-target.log"; READY=$(wait_ready 300)
timed "backend boot on the restored database (to readiness UP)" "${READY}s"
BOOT="$WORK/boot-target.log"
grep -q "can be entered" "$BOOT" || die "TenantRuntimeRoleCheck did not log that tms_app can be entered"
grep -q "Successfully applied" "$BOOT" && die "Flyway applied a migration on the restored database - the jar and the dump disagree"
grep -qE "up to date|No migration necessary" "$BOOT" || die "Flyway did not report the schema up to date"
head -1 "$BOOT" | python3 -c 'import json,sys; json.loads(sys.stdin.readline())' 2>/dev/null \
  || die "TMS_LOG_FORMAT=ecs did not produce JSON log lines"
ok "role check, Flyway (nothing to migrate) and JSON logs as expected"

BASE="http://127.0.0.1:$APP_PORT"
[ "$(http_code "$BASE/actuator/health/liveness")" = 200 ] || die "liveness not UP"
[ "$(http_code "$BASE/actuator/prometheus")" = 404 ] || die "the scrape answered without the token"
[ "$(http_code "$BASE/actuator/info")" = 401 ] || die "/actuator/info answered an anonymous caller"
sleep 6 # one gauge sample
SCRAPE="$(curl -s --max-time 10 -H "Authorization: Bearer $SCRAPE_TOKEN" "$BASE/actuator/prometheus")"
printf '%s' "$SCRAPE" | grep -q 'tms_outbox_pending{.*outbox="webhook"' || die "scrape lacks tms_outbox_pending"
printf '%s' "$SCRAPE" | grep -q 'environment="rehearsal"' || die "scrape lacks the environment tag"
# Kept beside the results: the metric names ops/monitoring/ queries, as this build publishes them.
[ -n "$RESULTS" ] && printf '%s\n' "$SCRAPE" | grep -v '^#' | sed 's/[{ ].*//' | sort -u > "${RESULTS%.*}.metric-names.txt"
curl -s --max-time 10 "$BASE/api/v1/system/info" | grep -q '"prod"' || die "system/info does not report profile prod"
ok "probes, scrape (with/without token), info and system/info as expected"

# --------------------------------------------------------------------------------------------
# 7. database outage: readiness DOWN, liveness UP; and back
# --------------------------------------------------------------------------------------------
log "outage: stopping the target database"
docker stop -t 5 "$DST" >/dev/null
T=$SECONDS
until [ "$(http_code "$BASE/actuator/health/readiness" 45)" = 503 ]; do
  [ $((SECONDS - T)) -gt 120 ] && die "readiness never went DOWN with the database stopped"
  sleep 1
done
DOWN_AFTER=$((SECONDS - T))
LIVE="$(http_code "$BASE/actuator/health/liveness" 10)"
[ "$LIVE" = 200 ] || die "liveness went $LIVE with the database down - the platform would restart a healthy JVM"
timed "outage: readiness DOWN after (liveness stayed UP)" "${DOWN_AFTER}s"
ok "readiness DOWN, liveness UP"

docker start "$DST" >/dev/null; wait_cluster "$DST"
T=$SECONDS
until [ "$(http_code "$BASE/actuator/health/readiness" 45)" = 200 ]; do
  [ $((SECONDS - T)) -gt 180 ] && die "readiness did not recover after the database returned"
  sleep 1
done
timed "recovery: readiness UP again after the database returned" "$((SECONDS - T))s"
ok "readiness recovered without restarting the backend"
stop_backend

# --------------------------------------------------------------------------------------------
echo
SUMMARY="restore rehearsal $(date -u '+%Y-%m-%dT%H:%M:%SZ') . commit $(git -C "$REPO_ROOT" rev-parse --short HEAD) . image $IMAGE ($PLATFORM on $(uname -m)) . V$LATEST . $ORDERS synthetic orders . source $DB_SIZE . dump $DUMP_BYTES bytes"
printf '%s\n' "$SUMMARY"
for line in "${TIMINGS[@]}"; do printf '  %s\n' "$line"; done
if [ -n "$RESULTS" ]; then
  { printf '%s\n' "$SUMMARY"; for line in "${TIMINGS[@]}"; do printf '  %s\n' "$line"; done
    printf '\nsource fingerprint:\n'; sed 's/^/  /' "$BACKUP/source.fingerprint"; } > "$RESULTS"
fi
