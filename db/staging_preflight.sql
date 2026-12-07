\set ON_ERROR_STOP on
BEGIN READ ONLY;
SELECT current_user, session_user, current_setting('server_version') AS server_version,
       current_setting('transaction_read_only') AS read_only,
       has_database_privilege(current_database(), 'CREATE') AS can_provision_schema;
SELECT rolname FROM pg_catalog.pg_roles
WHERE rolname IN ('raksha_runtime', 'raksha_migrator');
SELECT nspname FROM pg_catalog.pg_namespace WHERE nspname = 'raksha_backend';
ROLLBACK;
