-- Run once as the approved provisioning administrator via psql.
-- Supply passwords later using psql's interactive \password command.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';

CREATE ROLE raksha_migrator LOGIN NOSUPERUSER NOCREATEROLE NOCREATEDB
    NOINHERIT NOREPLICATION NOBYPASSRLS;
CREATE ROLE raksha_runtime LOGIN NOSUPERUSER NOCREATEROLE NOCREATEDB
    NOINHERIT NOREPLICATION NOBYPASSRLS;

-- Keep existing database-wide PUBLIC grants, including TEMP.
ALTER ROLE raksha_runtime SET search_path = pg_catalog, pg_temp;
ALTER ROLE raksha_migrator SET search_path = pg_catalog, pg_temp;

-- PostgreSQL 17 requires the provisioner to be able to SET ROLE to the schema owner.
DO $$
BEGIN
    EXECUTE format('GRANT raksha_migrator TO %I WITH SET TRUE', current_user);
END
$$;

CREATE SCHEMA raksha_backend AUTHORIZATION raksha_migrator;
-- Custom schemas have no PUBLIC USAGE by default. The existing database ACL
-- already grants CONNECT through PUBLIC. Leave both ACLs unchanged.
GRANT USAGE ON SCHEMA raksha_backend TO raksha_runtime;

DO $$
BEGIN
    EXECUTE format('REVOKE raksha_migrator FROM %I', current_user);
END
$$;

COMMIT;
