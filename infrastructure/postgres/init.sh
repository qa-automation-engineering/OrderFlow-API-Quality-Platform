#!/usr/bin/env bash
set -euo pipefail
# Executed only by the official PostgreSQL entrypoint on an empty data directory.
for service in order inventory payment delivery notification; do
  upper=${service^^}; variable="DB_${upper}_PASSWORD"; password=${!variable:?required database password}; db="${service}_db"; role="${service}_app"
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres -v db="$db" -v role="$role" -v password="$password" -v reader="${service}_reader" -v readpass="$DB_READER_PASSWORD" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'role', :'password') \gexec
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'reader', :'readpass') \gexec
SELECT format('CREATE DATABASE %I OWNER %I', :'db', :'role') \gexec
SELECT format('REVOKE CONNECT ON DATABASE %I FROM PUBLIC', :'db') \gexec
SELECT format('GRANT CONNECT ON DATABASE %I TO %I', :'db', :'reader') \gexec
SQL
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$db" -v role="$role" -v reader="${service}_reader" <<'SQL'
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
SELECT format('GRANT USAGE ON SCHEMA public TO %I', :'reader') \gexec
SELECT format('ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public GRANT SELECT ON TABLES TO %I', :'role', :'reader') \gexec
SQL
done
