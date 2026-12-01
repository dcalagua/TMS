#!/usr/bin/env bash
# Creates the next Flyway migration file - and, with --neutralise, the forward fix for a bad one
# (docs/operations/ROLLBACK.md section 3). Applied migrations are immutable: a bad migration is never
# edited or "repaired", it is followed by a new one that undoes its effect.
#
# USAGE
#   scripts/ops/new-migration.sh <snake_case_name>
#   scripts/ops/new-migration.sh --neutralise <V-number> <snake_case_name>
#
#   Writes backend/tms-api/src/main/resources/db/migration/V<next>__<name>.sql with the header the
#   conventions expect, and prints its path. It never touches an existing file. With --neutralise the
#   template quotes the bad migration's statements as a checklist of what to undo.
#
# EXIT 0 created . 1 refused . 2 usage
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
DIR="$REPO_ROOT/backend/tms-api/src/main/resources/db/migration"
BAD=""
if [ "${1:-}" = "--neutralise" ]; then BAD="${2:-}"; shift 2; fi
NAME="${1:-}"
[[ "$NAME" =~ ^[a-z0-9_]+$ ]] || { echo "usage: $0 [--neutralise <V-number>] <snake_case_name>" >&2; exit 2; }

LAST="$(find "$DIR" -name 'V*__*.sql' | sed -n 's#.*/V\([0-9][0-9]*\)__.*#\1#p' | sort -n | tail -1)"
NEXT=$((LAST + 1))
FILE="$DIR/V${NEXT}__${NAME}.sql"
[ ! -e "$FILE" ] || { echo "$FILE exists" >&2; exit 1; }

if [ -n "$BAD" ]; then
  BAD="${BAD#V}"
  BAD_FILE="$(find "$DIR" -name "V${BAD}__*.sql" | head -1)"
  [ -n "$BAD_FILE" ] || { echo "no migration V$BAD" >&2; exit 1; }
  {
    printf -- '-- TMS by EBIM - V%s neutralises V%s (%s).\n' "$NEXT" "$BAD" "$(basename "$BAD_FILE")"
    printf -- '--\n-- WHY: <what V%s broke, observed where, incident/ticket>.\n' "$BAD"
    printf -- '--\n-- V%s stays applied and unedited (Flyway checksums, ADR-002); this migration undoes its\n' "$BAD"
    printf -- '-- effect going forward. Every statement must be safe on a database where V%s ran AND on\n' "$BAD"
    printf -- '-- one restored from before it was fixed: guard with IF EXISTS / IF NOT EXISTS.\n'
    printf -- '--\n-- Checklist - the statements of V%s, each to be reverted, kept, or replaced:\n' "$BAD"
    grep -Ei '^[[:space:]]*(CREATE|ALTER|DROP|GRANT|REVOKE|INSERT|UPDATE|DELETE|COMMENT)' "$BAD_FILE" \
      | sed 's/^[[:space:]]*/--   [ ] /' | cut -c1-160
    printf -- '--\n-- Typical inverses: ADD CONSTRAINT -> DROP CONSTRAINT IF EXISTS; CREATE INDEX -> DROP INDEX\n'
    printf -- '-- IF EXISTS; ADD COLUMN ... NOT NULL -> ALTER COLUMN ... DROP NOT NULL (never DROP COLUMN in\n'
    printf -- '-- the same release: older builds may still write it); CREATE POLICY -> DROP POLICY IF EXISTS;\n'
    printf -- '-- REVOKE -> GRANT ... TO tms_app; a data UPDATE -> an UPDATE from a backup table, if V%s kept one.\n' "$BAD"
    printf -- '\n-- Schema-qualify every object (tms.<name>), as every migration here does.\n\n'
  } > "$FILE"
else
  {
    printf -- '-- TMS by EBIM - V%s %s.\n--\n-- WHY: <the requirement, ADR or ticket>.\n--\n' "$NEXT" "$(printf '%s' "$NAME" | tr '_' ' ')"
    printf -- '-- Release-safe (docs/operations/ROLLBACK.md section 2): additive; a new NOT NULL column has a\n'
    printf -- '-- DEFAULT; nothing the previous build reads or writes is dropped or renamed in this release.\n'
    printf -- '-- New tables: ENABLE ROW LEVEL SECURITY, grants to tms_app by name (MigrationConventionTest).\n'
    printf -- '\n-- Schema-qualify every object (tms.<name>), as every migration here does.\n\n'
  } > "$FILE"
fi
echo "$FILE"
