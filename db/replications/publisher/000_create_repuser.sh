#!/usr/bin/env bash
set -euo pipefail
: "${REPLICATION_USER:?REPLICATION_USER is not set}"
: "${REPLICATION_PASSWORD:?REPLICATION_PASSWORD is not set}"
psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
  -v rep_user="$REPLICATION_USER" \
  -v rep_password="$REPLICATION_PASSWORD" <<'SQL'
CREATE ROLE :"rep_user" WITH LOGIN REPLICATION PASSWORD :'rep_password';
SQL
