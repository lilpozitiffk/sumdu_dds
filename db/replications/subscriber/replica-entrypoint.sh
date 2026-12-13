#!/usr/bin/env bash
set -euo pipefail
: "${REPLICATION_USER:?REPLICATION_USER is not set}"
: "${REPLICATION_PASSWORD:?REPLICATION_PASSWORD is not set}"
PRIMARY_HOST="${PRIMARY_HOST:-db}"
REPLICA_NAME="${REPLICA_NAME:-replica1}"
REPLICA_SLOT="${REPLICA_NAME}_slot"
export PGPASSWORD="$REPLICATION_PASSWORD"

if [ ! -s "$PGDATA/PG_VERSION" ]; then
  mkdir -p "$PGDATA"
  chown -R postgres:postgres "$(dirname "$PGDATA")"
  chmod 0700 "$PGDATA"

  until pg_isready -h "$PRIMARY_HOST" -p 5432 -U "$REPLICATION_USER"; do
    echo "Waiting for primary $PRIMARY_HOST"
    sleep 2
  done

  create_slot="--create-slot"
  if psql -h "$PRIMARY_HOST" -U "$REPLICATION_USER" -d postgres -tAc \
      "SELECT 1 FROM pg_replication_slots WHERE slot_name = '$REPLICA_SLOT'" | grep -q 1; then
    create_slot=""
  fi

  gosu postgres pg_basebackup -h "$PRIMARY_HOST" -p 5432 -U "$REPLICATION_USER" \
    -D "$PGDATA" --wal-method=stream $create_slot --slot="$REPLICA_SLOT" --checkpoint=fast

  gosu postgres bash -c "cat >> '$PGDATA/postgresql.auto.conf'" <<CONF
primary_conninfo = 'host=$PRIMARY_HOST port=5432 user=$REPLICATION_USER password=$REPLICATION_PASSWORD application_name=$REPLICA_NAME'
primary_slot_name = '$REPLICA_SLOT'
CONF
  gosu postgres touch "$PGDATA/standby.signal"
fi

unset PGPASSWORD
exec docker-entrypoint.sh "$@"
