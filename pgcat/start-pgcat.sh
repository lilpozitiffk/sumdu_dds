#!/bin/sh
set -eu
: "${DB_NAME:?DB_NAME is not set}"
: "${DB_USER:?DB_USER is not set}"
: "${DB_PASSWORD:?DB_PASSWORD is not set}"
: "${PGCAT_ADMIN_USER:?PGCAT_ADMIN_USER is not set}"
: "${PGCAT_ADMIN_PASSWORD:?PGCAT_ADMIN_PASSWORD is not set}"
sed \
  -e "s|__DB_NAME__|${DB_NAME}|g" \
  -e "s|__DB_USER__|${DB_USER}|g" \
  -e "s|__DB_PASSWORD__|${DB_PASSWORD}|g" \
  -e "s|__PGCAT_ADMIN_USER__|${PGCAT_ADMIN_USER}|g" \
  -e "s|__PGCAT_ADMIN_PASSWORD__|${PGCAT_ADMIN_PASSWORD}|g" \
  -e "s|__PGCAT_POOL_SIZE__|${PGCAT_POOL_SIZE:-20}|g" \
  -e "s|__PGCAT_PRIMARY_READS__|${PGCAT_PRIMARY_READS:-false}|g" \
  /etc/pgcat/pgcat.toml.template > /tmp/pgcat.toml
exec pgcat /tmp/pgcat.toml
