#!/usr/bin/env bash
set -euo pipefail
psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
  -v standby_names="${SYNC_STANDBY_NAMES:-}" \
  -v commit_mode="${SYNC_COMMIT:-on}" <<'SQL'
ALTER SYSTEM SET synchronous_standby_names = :'standby_names';
ALTER SYSTEM SET synchronous_commit = :'commit_mode';
SQL
