#!/usr/bin/env bash
set -euo pipefail
: "${REPLICATION_USER:?REPLICATION_USER is not set}"
: "${REPLICATION_PASSWORD:?REPLICATION_PASSWORD is not set}"
psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
  -v rep_user="$REPLICATION_USER" \
  -v rep_password="$REPLICATION_PASSWORD" <<'SQL'
CREATE ROLE :"rep_user" WITH LOGIN REPLICATION PASSWORD :'rep_password';
SELECT format('GRANT CONNECT ON DATABASE %I TO %I', current_database(), :'rep_user') \gexec
GRANT USAGE ON SCHEMA public TO :"rep_user";
GRANT SELECT ON ALL TABLES IN SCHEMA public TO :"rep_user";
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON TABLES TO :"rep_user";
SQL
