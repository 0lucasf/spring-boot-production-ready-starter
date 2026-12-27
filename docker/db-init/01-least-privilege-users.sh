#!/usr/bin/env bash
# Runs once, on first initialization of an EMPTY data volume (official
# PostgreSQL image entrypoint). Creates the two application roles:
#   app_migrator - owns the schema, runs Flyway migrations (DDL)
#   app_runtime  - DML only (SELECT/INSERT/UPDATE/DELETE), no DDL
# The bootstrap superuser (starter_admin) is only used for this setup and
# for operator tasks; the application never connects as superuser.
# Existing volumes are NOT re-initialized: see README "Existing volumes".
set -euo pipefail

: "${MIGRATION_DB_PASSWORD:?MIGRATION_DB_PASSWORD is required}"
: "${DB_PASSWORD:?DB_PASSWORD is required}"

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  -v migrator_password="$MIGRATION_DB_PASSWORD" \
  -v runtime_password="$DB_PASSWORD" <<'SQL'
CREATE ROLE app_migrator LOGIN PASSWORD :'migrator_password';
CREATE ROLE app_runtime LOGIN PASSWORD :'runtime_password';
ALTER DATABASE :"DBNAME" OWNER TO app_migrator;
REVOKE ALL ON DATABASE :"DBNAME" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"DBNAME" TO app_migrator, app_runtime;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
ALTER SCHEMA public OWNER TO app_migrator;
GRANT USAGE ON SCHEMA public TO app_runtime;
-- Tables/sequences Flyway creates later (as app_migrator) automatically
-- grant DML to the runtime role; app_runtime can never create/drop objects.
ALTER DEFAULT PRIVILEGES FOR ROLE app_migrator IN SCHEMA public
  GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO app_runtime;
ALTER DEFAULT PRIVILEGES FOR ROLE app_migrator IN SCHEMA public
  GRANT USAGE, SELECT ON SEQUENCES TO app_runtime;
SQL
