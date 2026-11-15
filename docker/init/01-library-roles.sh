#!/bin/sh
# Runs only on an empty PostgreSQL data directory. Keep this file LF-encoded.
set -eu
: "${DB_MIGRATION_PASSWORD:?DB_MIGRATION_PASSWORD must be set}"
: "${DB_PASSWORD:?DB_PASSWORD must be set}"

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'SQL'
\getenv migration_password DB_MIGRATION_PASSWORD
\getenv app_password DB_PASSWORD
BEGIN;
CREATE ROLE library_migrator LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD :'migration_password';
CREATE ROLE library_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD :'app_password';

REVOKE ALL ON DATABASE library FROM PUBLIC;
GRANT CONNECT ON DATABASE library TO library_migrator, library_app;
ALTER SCHEMA public OWNER TO library_migrator;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO library_app;

-- Migration 006 grants access only to catalogue tables, never Liquibase metadata.
COMMIT;
SQL
