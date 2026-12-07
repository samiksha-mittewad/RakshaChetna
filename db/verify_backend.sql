\set ON_ERROR_STOP on
BEGIN READ ONLY;
SET LOCAL search_path = pg_catalog, pg_temp;
SELECT rolname, rolcanlogin, rolsuper, rolcreaterole, rolcreatedb, rolreplication, rolbypassrls,
       has_database_privilege(oid, current_database(), 'CREATE') AS can_create_schema,
       has_database_privilege(oid, current_database(), 'TEMP') AS inherited_temp_allowed,
       has_schema_privilege(oid, 'raksha_backend', 'USAGE') AS backend_usage,
       has_schema_privilege(oid, 'raksha_backend', 'CREATE') AS backend_create,
       has_schema_privilege(oid, 'public', 'CREATE') AS public_create,
       EXISTS (SELECT FROM pg_auth_members WHERE member = pg_roles.oid) AS has_memberships,
       EXISTS (
           SELECT FROM pg_shdepend
           WHERE refclassid = 'pg_authid'::regclass AND refobjid = pg_roles.oid AND deptype = 'o'
       ) AS owns_objects
FROM pg_roles WHERE rolname IN ('raksha_runtime', 'raksha_migrator') ORDER BY rolname;

SELECT nspname, pg_get_userbyid(nspowner) AS owner
FROM pg_namespace WHERE nspname = 'raksha_backend';

-- Run as the administrator. The following two result sets should have no rows.
SELECT ns.nspname AS unexpected_runtime_schema_access
FROM pg_namespace AS ns
JOIN pg_roles AS role ON role.rolname = 'raksha_runtime'
WHERE ns.nspname !~ '^pg_(toast_)?temp_'
  AND (has_schema_privilege(role.oid, ns.oid, 'CREATE')
       OR (ns.nspname IN ('auth', 'raksha_private')
           AND has_schema_privilege(role.oid, ns.oid, 'USAGE')));

SELECT rel.relname AS unexpected_runtime_public_access
FROM pg_class AS rel
JOIN pg_namespace AS ns ON ns.oid = rel.relnamespace
JOIN pg_roles AS role ON role.rolname = 'raksha_runtime'
WHERE ns.nspname = 'public' AND (
    (rel.relkind IN ('r', 'p', 'v', 'm', 'f') AND (
        has_table_privilege(
            role.oid, rel.oid, 'INSERT,SELECT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER,MAINTAIN'
        )
        OR has_any_column_privilege(role.oid, rel.oid, 'SELECT,INSERT,UPDATE,REFERENCES')
    ))
    OR (rel.relkind = 'S' AND has_sequence_privilege(role.oid, rel.oid, 'USAGE,SELECT,UPDATE'))
);

-- Diagnostic only. Supabase may grant these functions through PUBLIC.
SELECT p.proname, has_function_privilege(role.oid, p.oid, 'EXECUTE') AS runtime_can_execute
FROM pg_proc AS p
JOIN pg_namespace AS ns ON ns.oid = p.pronamespace
JOIN pg_roles AS role ON role.rolname = 'raksha_runtime'
WHERE ns.nspname = 'pg_catalog' AND p.proname IN ('lo_creat', 'lo_create', 'lo_from_bytea')
ORDER BY p.proname;
ROLLBACK;
