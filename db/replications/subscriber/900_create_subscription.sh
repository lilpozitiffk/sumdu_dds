#!/usr/bin/env bash
set -euo pipefail
: "${REPLICATION_USER:?REPLICATION_USER is not set}"
: "${REPLICATION_PASSWORD:?REPLICATION_PASSWORD is not set}"
conninfo="host=${PUBLISHER_HOST:-db} port=5432 dbname=${POSTGRES_DB} user=${REPLICATION_USER} password=${REPLICATION_PASSWORD}"
psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v conninfo="$conninfo" <<'SQL'
CREATE SUBSCRIPTION tp_sub
CONNECTION :'conninfo'
PUBLICATION tp_pub
WITH (create_slot = true, slot_name = 'tp_sub_slot', copy_data = true, enabled = true);
SQL
