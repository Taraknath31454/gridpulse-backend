#!/bin/sh
set -eu

: "${POSTGRES_USER:=postgres}"
: "${GRIDPULSE_METER_DB_USERNAME:=gridpulse_meter_app}"
: "${GRIDPULSE_METER_DB_PASSWORD:?Set GRIDPULSE_METER_DB_PASSWORD}"
: "${GRIDPULSE_USAGE_DB_USERNAME:=gridpulse_usage_app}"
: "${GRIDPULSE_USAGE_DB_PASSWORD:?Set GRIDPULSE_USAGE_DB_PASSWORD}"
: "${GRIDPULSE_ALERT_DB_USERNAME:=gridpulse_alert_app}"
: "${GRIDPULSE_ALERT_DB_PASSWORD:?Set GRIDPULSE_ALERT_DB_PASSWORD}"
: "${GRIDPULSE_SEED_FROM_EXPORT:=true}"

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
  -v meter_user="$GRIDPULSE_METER_DB_USERNAME" \
  -v meter_pass="$GRIDPULSE_METER_DB_PASSWORD" \
  -v usage_user="$GRIDPULSE_USAGE_DB_USERNAME" \
  -v usage_pass="$GRIDPULSE_USAGE_DB_PASSWORD" \
  -v alert_user="$GRIDPULSE_ALERT_DB_USERNAME" \
  -v alert_pass="$GRIDPULSE_ALERT_DB_PASSWORD" <<'EOSQL'
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'meter_user', :'meter_pass')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'meter_user')
\gexec

SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'usage_user', :'usage_pass')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'usage_user')
\gexec

SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'alert_user', :'alert_pass')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'alert_user')
\gexec

SELECT format('CREATE DATABASE gridpulse_meter OWNER %I', :'meter_user')
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'gridpulse_meter')
\gexec

SELECT format('CREATE DATABASE gridpulse_usage OWNER %I', :'usage_user')
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'gridpulse_usage')
\gexec

SELECT format('CREATE DATABASE gridpulse_alert OWNER %I', :'alert_user')
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'gridpulse_alert')
\gexec
EOSQL

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname gridpulse_meter \
  -v meter_user="$GRIDPULSE_METER_DB_USERNAME" <<'EOSQL'
CREATE TABLE IF NOT EXISTS public.meters (
    id varchar(255) NOT NULL PRIMARY KEY,
    current_load double precision NOT NULL,
    device_name varchar(255),
    facility varchar(255),
    frequency double precision NOT NULL,
    health varchar(255),
    last_communication timestamp(6) with time zone,
    status varchar(255),
    voltage double precision NOT NULL,
    zone varchar(255)
);
SELECT format('ALTER TABLE public.meters OWNER TO %I', :'meter_user') \gexec
EOSQL

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname gridpulse_usage \
  -v usage_user="$GRIDPULSE_USAGE_DB_USERNAME" <<'EOSQL'
CREATE TABLE IF NOT EXISTS public.usage_readings (
    id varchar(255) NOT NULL PRIMARY KEY,
    energy_kwh double precision NOT NULL,
    frequency double precision NOT NULL,
    meter_id varchar(255),
    power_factor double precision NOT NULL,
    power_kw double precision NOT NULL,
    "timestamp" timestamp(6) with time zone,
    voltage double precision NOT NULL
);
SELECT format('ALTER TABLE public.usage_readings OWNER TO %I', :'usage_user') \gexec
EOSQL

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname gridpulse_alert \
  -v alert_user="$GRIDPULSE_ALERT_DB_USERNAME" <<'EOSQL'
CREATE TABLE IF NOT EXISTS public.alerts (
    id varchar(255) NOT NULL PRIMARY KEY,
    current_value double precision NOT NULL,
    description varchar(255),
    meter_id varchar(255),
    recommended_action varchar(255),
    severity varchar(255),
    status varchar(255),
    threshold double precision NOT NULL,
    "timestamp" timestamp(6) with time zone,
    type varchar(255),
    reading_id varchar(255)
);
CREATE TABLE IF NOT EXISTS public.anomalies (
    id varchar(255) NOT NULL PRIMARY KEY,
    actual_value double precision NOT NULL,
    confidence double precision NOT NULL,
    difference_percent double precision NOT NULL,
    expected_value double precision NOT NULL,
    meter_id varchar(255),
    recommended_action varchar(255),
    severity varchar(255),
    status varchar(255),
    "timestamp" timestamp(6) with time zone,
    type varchar(255)
);
SELECT format('ALTER TABLE public.alerts OWNER TO %I', :'alert_user') \gexec
SELECT format('ALTER TABLE public.anomalies OWNER TO %I', :'alert_user') \gexec
EOSQL

if [ "$GRIDPULSE_SEED_FROM_EXPORT" = "true" ]; then
  if [ -f /seed/meters.csv ]; then
    psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname gridpulse_meter <<'EOSQL'
COPY public.meters (id, current_load, device_name, facility, frequency, health, last_communication, status, voltage, zone)
FROM '/seed/meters.csv' WITH (FORMAT csv, HEADER true);
EOSQL
  fi

  if [ -f /seed/usage_readings.csv ]; then
    psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname gridpulse_usage <<'EOSQL'
COPY public.usage_readings (id, energy_kwh, frequency, meter_id, power_factor, power_kw, "timestamp", voltage)
FROM '/seed/usage_readings.csv' WITH (FORMAT csv, HEADER true);
EOSQL
  fi

  if [ -f /seed/alerts.csv ]; then
    psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname gridpulse_alert <<'EOSQL'
COPY public.alerts (id, current_value, description, meter_id, recommended_action, severity, status, threshold, "timestamp", type, reading_id)
FROM '/seed/alerts.csv' WITH (FORMAT csv, HEADER true);
EOSQL
  fi

  if [ -f /seed/anomalies.csv ]; then
    psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname gridpulse_alert <<'EOSQL'
COPY public.anomalies (id, actual_value, confidence, difference_percent, expected_value, meter_id, recommended_action, severity, status, "timestamp", type)
FROM '/seed/anomalies.csv' WITH (FORMAT csv, HEADER true);
EOSQL
  fi
fi
