#!/usr/bin/env bash
# Logical backup of the TMS application schema: pg_dump of `tms` (custom format), plus everything a
# restore needs that pg_dump does not carry. The complement of Supabase PITR, not a replacement for it
# (docs/operations/BACKUP_AND_RESTORE.md section 11).
#
# WHAT IT WRITES, into <out-dir>/tms-<UTC timestamp>/
#   tms.dump             pg_dump -Fc -n tms: tables, data, functions, policies, grants, Flyway history
#   source.fingerprint   scripts/ops/verify-restore.sh against the source, taken BEFORE the dump: the
#                        baseline a restore is compared with (migrations, history md5, policies...)
#   roles.sql            what -n tms never carries: role tms_app, the GRANT that
#                        lets the backend's connection role enter it, and CREATE EXTENSION for every
#                        extension of the source (postgis, btree_gist). Run it on the target BEFORE
#                        pg_restore (BACKUP_AND_RESTORE.md section 5)
#   manifest.txt         when, from which server, which client, latest migration, size, sha256
#   restore.toc          pg_restore -l of the archive (what is inside, for section 6 replays)
#
# WHAT IT DOES NOT CARRY - read before relying on it
#   * Supabase Auth users (schema `auth`) - TMS keeps only auth_user_id; the credentials live in Auth.
#     A logical restore of `tms` into a NEW Supabase project gives users who cannot sign in until they
#     are re-invited. Supabase PITR / daily backups carry Auth; this script does not.
#   * Storage objects (bucket tms-evidence: POD photos, signatures, video) - only their keys are in
#     `tms`. Back the bucket up separately (BACKUP_AND_RESTORE.md section 11).
#   * PostGIS itself and anything outside `tms` (public, auth, storage, extensions).
#   * Roles: see roles.sql above.
#
# USAGE
#   scripts/ops/backup-db.sh --out <dir> [--connection-role <name>] -- <psql/pg_dump connection args>
#
#   --out              directory to create the backup folder in. It will hold every tenant's rows:
#                      keep it off the database host, encrypted at rest, access-controlled
#   --connection-role  the role the BACKEND connects as, written into roles.sql
#                      (default: the role this script connects as)
#   --                 passed verbatim to psql and pg_dump, e.g. -h <host> -p 5432 -U postgres -d postgres
#                      Password: PGPASSWORD or ~/.pgpass, never an argument (it would be in `ps`)
#
#   PG_CLIENT_PREFIX   optional command prefix for psql/pg_dump/pg_restore, e.g.
#                      "docker exec -i <container>" to use the client tools of the server's own image -
#                      the way scripts/ops/rehearse-restore.sh runs it. Otherwise the client on PATH is
#                      used and must be the SAME major version as the server or newer (checked).
#
# Read-only on the source: every session runs with default_transaction_read_only=on.
#
# EXIT 0 backup written . 1 a step failed (partial folder is removed) . 2 usage error
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT=""
CONNECTION_ROLE=""
CONN_ARGS=()

while [ $# -gt 0 ]; do
  case "$1" in
    --out) OUT="${2:-}"; shift 2 ;;
    --connection-role) CONNECTION_ROLE="${2:-}"; shift 2 ;;
    --) shift; CONN_ARGS=("$@"); break ;;
    -h|--help) sed -n '2,42p' "$0"; exit 0 ;;
    *) printf 'unknown argument: %s (try --help)\n' "$1" >&2; exit 2 ;;
  esac
done
[ -n "$OUT" ] || { printf -- '--out is required\n' >&2; exit 2; }

# shellcheck disable=SC2206  # the prefix is meant to be word-split ("docker exec -i name")
PREFIX=(${PG_CLIENT_PREFIX:-})
export PGOPTIONS="${PGOPTIONS:+$PGOPTIONS }-c default_transaction_read_only=on"

log()  { printf '\033[1;34m==>\033[0m %s\n' "$*" >&2; }
fail() { printf '\033[1;31m[fail]\033[0m %s\n' "$*" >&2; exit 1; }

q() { "${PREFIX[@]+"${PREFIX[@]}"}" psql -X -w -q -A -t -v ON_ERROR_STOP=1 "${CONN_ARGS[@]+"${CONN_ARGS[@]}"}" -c "SET default_transaction_read_only = on" -c "$1"; }

STAMP="$(date -u '+%Y%m%dT%H%M%SZ')"
DEST="$OUT/tms-$STAMP"
mkdir -p "$DEST"
chmod 700 "$DEST"
cleanup_on_failure() { rm -rf "$DEST"; }
trap cleanup_on_failure ERR

# ---------------------------------------------------------------------------------------------
log "pre-flight"
SERVER_NUM="$(q "SHOW server_version_num")" || fail "cannot reach the database with the given arguments"
SERVER_MAJOR=$((SERVER_NUM / 10000))
CLIENT_VERSION="$("${PREFIX[@]+"${PREFIX[@]}"}" pg_dump --version | awk '{print $NF}')"
CLIENT_MAJOR="${CLIENT_VERSION%%.*}"
if [ "$CLIENT_MAJOR" -lt "$SERVER_MAJOR" ]; then
  fail "pg_dump $CLIENT_VERSION is older than the server ($SERVER_MAJOR): pg_dump refuses newer servers"
fi
if [ "$CLIENT_MAJOR" -gt "$SERVER_MAJOR" ]; then
  log "note: pg_dump $CLIENT_VERSION is newer than the server ($SERVER_MAJOR). The dump is fine; restore it with a pg_restore of the TARGET's major version"
fi
[ "$(q "SELECT to_regclass('tms.flyway_schema_history') IS NOT NULL")" = "t" ] \
  || fail "schema tms has no flyway_schema_history: wrong database?"
CONNECTED_AS="$(q "SELECT current_user")"
CONNECTION_ROLE="${CONNECTION_ROLE:-$CONNECTED_AS}"
LATEST="$(q "SELECT version FROM tms.flyway_schema_history WHERE success AND version IS NOT NULL ORDER BY installed_rank DESC LIMIT 1")"
log "server $SERVER_NUM, pg_dump $CLIENT_VERSION, connected as $CONNECTED_AS, schema at V$LATEST"

# ---------------------------------------------------------------------------------------------
log "source fingerprint (before the dump)"
PG_CLIENT_PREFIX="${PG_CLIENT_PREFIX:-}" "$SCRIPT_DIR/verify-restore.sh" -- "${CONN_ARGS[@]}" \
  > "$DEST/source.fingerprint" || fail "the source does not pass verify-restore.sh - do not take a backup of a broken database without reading why"

# ---------------------------------------------------------------------------------------------
log "pg_dump -Fc -n tms"
STARTED=$SECONDS
"${PREFIX[@]+"${PREFIX[@]}"}" pg_dump -Fc -n tms --quote-all-identifiers "${CONN_ARGS[@]}" > "$DEST/tms.dump" \
  || fail "pg_dump failed"
DUMP_SECONDS=$((SECONDS - STARTED))
chmod 600 "$DEST/tms.dump"
"${PREFIX[@]+"${PREFIX[@]}"}" pg_restore -l < "$DEST/tms.dump" > "$DEST/restore.toc" || fail "the archive cannot be listed"
TOC_ENTRIES="$(grep -c '^[0-9]' "$DEST/restore.toc" || true)"
POLICY_ENTRIES="$(grep -c ' POLICY ' "$DEST/restore.toc" || true)"

# ---------------------------------------------------------------------------------------------
cat > "$DEST/roles.sql" <<SQL
-- The cluster-global objects a TMS database needs and pg_dump does not carry
-- (docs/operations/BACKUP_AND_RESTORE.md sections 2 and 5). Run on the TARGET, as the backend's
-- connection role (it needs CREATEROLE) or a superuser, BEFORE pg_restore. Idempotent.
DO \$\$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'tms_app') THEN
        CREATE ROLE tms_app NOLOGIN;
    END IF;
END
\$\$;
-- WITH SET TRUE is not optional on PostgreSQL 16+: without it every company-scoped request fails
-- with "permission denied to set role" (V13).
GRANT tms_app TO "$CONNECTION_ROLE" WITH SET TRUE;
SQL

# Extensions live outside `tms`, so -n tms does not carry them - and tms depends on them: PostGIS for
# geography columns, btree_gist for the exclusion constraints of V41/V48 (without it the restore fails
# with 'data type uuid has no default operator class for access method "gist"' and the appointment
# no-double-booking constraint is silently missing). Found by rehearse-restore.sh, 2026-11-30.
{
  printf '\n-- Extensions the source has, in the schema it has them. postgis is not a trusted extension:\n'
  printf -- '-- on a self-managed cluster a superuser creates it first; on Supabase it is available.\n'
  q "SELECT format('CREATE EXTENSION IF NOT EXISTS %I WITH SCHEMA %I;', e.extname, n.nspname)
       FROM pg_extension e JOIN pg_namespace n ON n.oid = e.extnamespace
      WHERE e.extname <> 'plpgsql' ORDER BY e.extname"
} >> "$DEST/roles.sql" || fail "could not list the source's extensions"
EXTENSIONS="$(q "SELECT string_agg(extname || ' ' || extversion, ', ' ORDER BY extname) FROM pg_extension WHERE extname <> 'plpgsql'")"

SIZE_BYTES="$(wc -c < "$DEST/tms.dump" | tr -d ' ')"
if command -v shasum >/dev/null 2>&1; then SHA="$(shasum -a 256 "$DEST/tms.dump" | awk '{print $1}')"
else SHA="$(sha256sum "$DEST/tms.dump" | awk '{print $1}')"; fi

cat > "$DEST/manifest.txt" <<EOF
taken_at_utc=$STAMP
server_version_num=$SERVER_NUM
pg_dump_version=$CLIENT_VERSION
connected_as=$CONNECTED_AS
connection_role_for_roles_sql=$CONNECTION_ROLE
latest_migration=V$LATEST
source_extensions=$EXTENSIONS
format=custom (-Fc), schema tms only (-n tms)
toc_entries=$TOC_ENTRIES
policy_entries=$POLICY_ENTRIES
dump_seconds=$DUMP_SECONDS
size_bytes=$SIZE_BYTES
sha256=$SHA
not_included=auth schema (Supabase Auth users), Storage objects (tms-evidence); roles and extensions are statements in roles.sql
EOF

trap - ERR
log "backup written to $DEST ($SIZE_BYTES bytes, $TOC_ENTRIES TOC entries, ${DUMP_SECONDS}s)"
printf '%s\n' "$DEST"
