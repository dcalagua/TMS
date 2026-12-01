#!/usr/bin/env bash
# Stops what scripts/e2e/full-stack-up.sh started: the backend and the frontend it launched (by their pid
# files under $E2E_HOME) and its own Supabase project (`tms-vn-e2e`). No other container is touched.
#
#   scripts/e2e/full-stack-down.sh           # stop, and drop this project's Docker volumes
#   scripts/e2e/full-stack-down.sh --keep    # stop, keep the volumes (the next --no-reset start is faster)

source "$(dirname "$0")/../lib.sh"

E2E_HOME="${E2E_HOME:-${XDG_CACHE_HOME:-$HOME/.cache}/tms-e2e}"
WORKDIR="$E2E_HOME/supabase-workdir"

VN_HOME="$E2E_HOME" "$REPO_ROOT/scripts/demo/valle-norte-up.sh" stop
if [ -f "$WORKDIR/supabase/config.toml" ]; then
  if [ "${1:-}" = "--keep" ]; then
    supabase stop --workdir "$WORKDIR"
  else
    supabase stop --workdir "$WORKDIR" --no-backup
  fi
fi
log "E2E stack stopped"
