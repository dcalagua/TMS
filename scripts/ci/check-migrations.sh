#!/usr/bin/env bash
# Migration conventions that need git, not a database: the fast gate CI runs before the 15-minute
# backend suite, and that scripts/ci/local-ci.sh runs locally.
#
#   1. Naming: every file is V<n>__<snake_case>.sql, versions are unique and contiguous from 1.
#      (MigrationConventionTest checks the same plus the SQL rules; this copy is here so the job fails
#      in seconds, before Maven has resolved a single dependency.)
#   2. Applied migrations are immutable (CLAUDE.md, ADR-002): compared with the base ref, no existing
#      migration file may be modified, renamed or deleted. Flyway would refuse to boot on a changed
#      checksum - in production, after the deploy started. This catches it in the pull request.
#   3. New migrations are numbered after the base's highest version, so two branches that both took
#      "the next number" collide here instead of at merge time.
#
# USAGE
#   scripts/ci/check-migrations.sh [--base <git ref>]
#
#   --base   what the change is compared with. Default: $GITHUB_BASE_REF (pull requests), else
#            origin/dev, else dev. Without any of them only check 1 runs, and says so.
#
# EXIT  0 all checks passed . 1 a check failed . 2 usage error
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
MIGRATIONS_REL="backend/tms-api/src/main/resources/db/migration"
MIGRATIONS="$REPO_ROOT/$MIGRATIONS_REL"

BASE=""
while [ $# -gt 0 ]; do
  case "$1" in
    --base) BASE="${2:-}"; shift 2 ;;
    -h|--help) sed -n '2,22p' "$0"; exit 0 ;;
    *) printf 'unknown argument: %s\n' "$1" >&2; exit 2 ;;
  esac
done

ok()   { printf '\033[1;32m[ ok ]\033[0m %s\n' "$1"; }
bad()  { printf '\033[1;31m[fail]\033[0m %s\n' "$1" >&2; FAILED=1; }
note() { printf '\033[1;34m[info]\033[0m %s\n' "$1"; }
FAILED=0

[ -d "$MIGRATIONS" ] || { printf 'no migration directory at %s\n' "$MIGRATIONS" >&2; exit 2; }

# ---------------------------------------------------------------------------------------------
# 1. Naming, uniqueness, contiguity
# ---------------------------------------------------------------------------------------------
VERSIONS_FILE="$(mktemp)"
trap 'rm -f "$VERSIONS_FILE"' EXIT
BAD_NAMES=""
for path in "$MIGRATIONS"/*; do
  name="$(basename "$path")"
  if [[ "$name" =~ ^V([0-9]+)__[a-z0-9_]+\.sql$ ]]; then
    printf '%s\n' "${BASH_REMATCH[1]}" >> "$VERSIONS_FILE"
  else
    BAD_NAMES="$BAD_NAMES $name"
  fi
done
if [ -n "$BAD_NAMES" ]; then
  bad "files not named V<n>__<snake_case>.sql:$BAD_NAMES"
else
  ok "every file is named V<n>__<snake_case>.sql"
fi

COUNT="$(wc -l < "$VERSIONS_FILE" | tr -d ' ')"
DUPLICATES="$(sort -n "$VERSIONS_FILE" | uniq -d | tr '\n' ' ')"
MAX="$(sort -n "$VERSIONS_FILE" | tail -1)"
if [ -n "$DUPLICATES" ]; then
  bad "duplicate versions: $DUPLICATES"
elif [ "$COUNT" != "$MAX" ]; then
  MISSING="$(seq 1 "$MAX" | sort > "$VERSIONS_FILE.all"; sort "$VERSIONS_FILE" | comm -23 "$VERSIONS_FILE.all" - | tr '\n' ' '; rm -f "$VERSIONS_FILE.all")"
  bad "versions are not contiguous from 1 to $MAX; missing: $MISSING"
else
  ok "versions V1..V$MAX are unique and contiguous ($COUNT files)"
fi

# ---------------------------------------------------------------------------------------------
# 2-3. Against the base ref
# ---------------------------------------------------------------------------------------------
if [ -z "$BASE" ]; then
  if [ -n "${GITHUB_BASE_REF:-}" ]; then BASE="origin/$GITHUB_BASE_REF"
  elif git -C "$REPO_ROOT" rev-parse --verify -q origin/dev >/dev/null; then BASE="origin/dev"
  elif git -C "$REPO_ROOT" rev-parse --verify -q dev >/dev/null; then BASE="dev"
  fi
fi

if [ -z "$BASE" ] || ! git -C "$REPO_ROOT" rev-parse --verify -q "$BASE" >/dev/null; then
  note "no base ref available (${BASE:-none}): immutability and numbering against the base were NOT checked"
else
  MERGE_BASE="$(git -C "$REPO_ROOT" merge-base "$BASE" HEAD)"
  note "comparing with $BASE (merge-base ${MERGE_BASE:0:12})"

  CHANGED="$(git -C "$REPO_ROOT" diff --name-status --no-renames "$MERGE_BASE" -- "$MIGRATIONS_REL" \
    | awk '$1 != "A" {print $1" "$2}')"
  # Uncommitted edits count too: local-ci runs before the commit exists.
  DIRTY="$(git -C "$REPO_ROOT" status --porcelain -- "$MIGRATIONS_REL" | awk '$1 != "??" && $1 != "A" {print $1" "$2}')"
  if [ -n "$CHANGED$DIRTY" ]; then
    bad "applied migrations were modified or removed (forward-only: add a new V<n+1> instead):"
    printf '%s\n%s\n' "$CHANGED" "$DIRTY" | sed '/^$/d; s/^/         /' >&2
  else
    ok "no existing migration was modified, renamed or removed"
  fi

  BASE_MAX="$(git -C "$REPO_ROOT" ls-tree --name-only "$MERGE_BASE" -- "$MIGRATIONS_REL/" \
    | sed -n 's#.*/V\([0-9][0-9]*\)__.*\.sql$#\1#p' | sort -n | tail -1)"
  BASE_MAX="${BASE_MAX:-0}"
  NEW="$(git -C "$REPO_ROOT" diff --name-only --diff-filter=A "$MERGE_BASE" -- "$MIGRATIONS_REL"; \
         git -C "$REPO_ROOT" ls-files --others --exclude-standard -- "$MIGRATIONS_REL")"
  LOW=""
  for file in $NEW; do
    v="$(basename "$file" | sed -n 's/^V\([0-9][0-9]*\)__.*/\1/p')"
    [ -n "$v" ] && [ "$v" -le "$BASE_MAX" ] && LOW="$LOW $(basename "$file")"
  done
  if [ -n "$LOW" ]; then
    bad "new migrations numbered at or below the base's V$BASE_MAX (renumber after rebasing):$LOW"
  else
    ok "new migrations, if any, come after the base's V$BASE_MAX"
  fi
fi

exit "$FAILED"
