#!/usr/bin/env bash
set -euo pipefail
: "${REGISTRY_ROLE:?set REGISTRY_ROLE to primary or replica}"

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres <<'SQL'
SELECT 'CREATE DATABASE registry' WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'registry')
\gexec
SQL

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname registry <<'SQL'
CREATE TABLE IF NOT EXISTS shard_map (
    shard_key CHAR(1) PRIMARY KEY CHECK (shard_key ~ '^[0-9a-f]$'),
    server TEXT NOT NULL,
    url TEXT NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
SQL

if [ "$REGISTRY_ROLE" = "primary" ]; then
  echo "registry: seeding shard_map and publishing it"
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname registry <<'SQL'
INSERT INTO shard_map (shard_key, server, url)
SELECT k, s, format('jdbc:postgresql://%s:5432/db_%s', s, k)
FROM (
    SELECT substr('0123456789abcdef', i + 1, 1) AS k, format('postgres_%s', lpad((i / 4)::text, 2, '0')) AS s
    FROM generate_series(0, 15) AS i
) seed
ON CONFLICT (shard_key) DO NOTHING;
CREATE PUBLICATION registry_pub FOR TABLE shard_map;
SQL
else
  : "${REGISTRY_PRIMARY:?set REGISTRY_PRIMARY}"
  : "${REGISTRY_NODE:?set REGISTRY_NODE}"
  echo "registry: subscribing to ${REGISTRY_PRIMARY}"
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname registry \
    -v sub="registry_sub_${REGISTRY_NODE}" \
    -v conn="host=${REGISTRY_PRIMARY} port=5432 dbname=registry user=${POSTGRES_USER} password=${POSTGRES_PASSWORD}" <<'SQL'
SELECT format('CREATE SUBSCRIPTION %I CONNECTION %L PUBLICATION registry_pub', :'sub', :'conn')
\gexec
SQL
fi
