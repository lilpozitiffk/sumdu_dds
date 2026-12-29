#!/bin/sh
set -eu
: "${SHARD_HOST:?SHARD_HOST is not set}"
: "${DB_USER:?DB_USER is not set}"
: "${DB_PASSWORD:?DB_PASSWORD is not set}"
: "${PGCAT_ADMIN_USER:?PGCAT_ADMIN_USER is not set}"
: "${PGCAT_ADMIN_PASSWORD:?PGCAT_ADMIN_PASSWORD is not set}"
POOL_SIZE="${PGCAT_POOL_SIZE:-5}"
DATABASES="${SHARD_ALL_DATABASES:-db_0 db_1 db_2 db_3 db_4 db_5 db_6 db_7 db_8 db_9 db_a db_b db_c db_d db_e db_f}"
OUT=/tmp/pgcat.toml
sed \
  -e "s|__PGCAT_ADMIN_USER__|${PGCAT_ADMIN_USER}|g" \
  -e "s|__PGCAT_ADMIN_PASSWORD__|${PGCAT_ADMIN_PASSWORD}|g" \
  /etc/pgcat/pgcat-shard.toml.template > "$OUT"
for db in $DATABASES; do
  cat >> "$OUT" <<POOL

[pools.${db}]
pool_mode = "transaction"
default_role = "primary"
query_parser_enabled = false
prepared_statements_cache_size = 500

[pools.${db}.users.0]
username = "${DB_USER}"
password = "${DB_PASSWORD}"
pool_size = ${POOL_SIZE}
min_pool_size = 0
statement_timeout = 0

[pools.${db}.shards.0]
database = "${db}"
servers = [["${SHARD_HOST}", 5432, "primary"]]
POOL
done
exec pgcat "$OUT"
