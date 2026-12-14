#!/usr/bin/env bash
set -euo pipefail

for db in ${SHARD_DATABASES:?set SHARD_DATABASES}; do
  echo "init-shard: creating database ${db}"
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres -v db="$db" <<'SQL'
SELECT format('CREATE DATABASE %I', :'db') WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = :'db')
\gexec
SQL
  for migration in /docker-entrypoint-migrations/*.sql; do
    echo "init-shard: ${db} <- $(basename "$migration")"
    psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$db" -f "$migration"
  done
done
