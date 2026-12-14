#!/usr/bin/env bash
set -euo pipefail
sed -i 's/^host all all all scram-sha-256$/host all all samenet scram-sha-256/' "${PGDATA}/pg_hba.conf"
echo "host replication ${REPLICATION_USER} samenet scram-sha-256" >> "${PGDATA}/pg_hba.conf"
