-- Approved full removal of the Phase 8.5.4 baseline only.
-- Stop backend clients, review dependencies, and downgrade to base first.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';
SET LOCAL search_path = pg_catalog, pg_temp;

DO $$
BEGIN
    EXECUTE format('GRANT raksha_migrator TO %I WITH SET TRUE', current_user);
END
$$;

SET LOCAL ROLE raksha_migrator;
DO $$
BEGIN
    IF to_regclass('raksha_backend.alembic_version') IS NOT NULL THEN
        LOCK TABLE raksha_backend.alembic_version IN ACCESS EXCLUSIVE MODE;
        IF EXISTS (SELECT FROM raksha_backend.alembic_version) THEN
            RAISE EXCEPTION 'Downgrade the backend baseline before removing its schema';
        END IF;
        DROP TABLE raksha_backend.alembic_version RESTRICT;
    END IF;
END
$$;
DROP SCHEMA raksha_backend RESTRICT;
RESET ROLE;

DO $$
BEGIN
    EXECUTE format('REVOKE raksha_migrator FROM %I', current_user);
END
$$;

-- DROP ROLE fails if anything else still depends on these roles.
DROP ROLE raksha_runtime;
DROP ROLE raksha_migrator;
COMMIT;
