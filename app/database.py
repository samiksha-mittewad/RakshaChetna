from pydantic import SecretStr
from sqlalchemy import create_engine, event
from sqlalchemy.engine import Engine, make_url
from sqlalchemy.exc import InvalidRequestError
from sqlalchemy.orm import Session, sessionmaker

from app.core.config import Settings


def create_postgres_engine(database_url: SecretStr, root_cert: str | None) -> Engine:
    connect_args = {"connect_timeout": 8, "sslmode": "verify-full", "gssencmode": "disable"}
    if root_cert is not None:
        connect_args["sslrootcert"] = root_cert
    return create_engine(
        database_url.get_secret_value(),
        connect_args=connect_args,
        pool_timeout=3,
        pool_pre_ping=True,
        hide_parameters=True,
    )


BACKEND_SCHEMA = "raksha_backend"
RUNTIME_ROLE = "raksha_runtime"
MIGRATION_ROLE = "raksha_migrator"


def require_login(database_url: SecretStr, role: str) -> None:
    url = make_url(database_url.get_secret_value())
    username = url.username or ""
    if username != role and not (
        (url.host or "").endswith(".pooler.supabase.com") and username.split(".")[0] == role
    ):
        raise ValueError(f"Expected the dedicated {role} PostgreSQL login")
    if {"user", "service"} & url.query.keys():
        raise ValueError("Database URL cannot override its dedicated PostgreSQL login")


def create_database_engine(settings: Settings) -> Engine | None:
    if settings.runtime_database_url is not None:
        require_login(settings.runtime_database_url, RUNTIME_ROLE)
        engine = create_postgres_engine(
            settings.runtime_database_url, settings.database_ssl_root_cert
        )
        event.listen(engine, "checkout", verify_runtime_login)
        return engine
    # Preserve the local, read-only connectivity probe from Phase 8.5.2.
    if settings.environment == "local" and settings.database_url is not None:
        engine = create_postgres_engine(settings.database_url, settings.database_ssl_root_cert)
        engine.update_execution_options(health_probe_only=True)
        return engine
    return None


def verify_runtime_login(connection, _record, _proxy) -> None:
    try:
        with connection.cursor() as cursor:
            # Discard session-local objects before checking ownership and reusing the session.
            cursor.execute("SET SESSION search_path = pg_catalog, pg_temp")
            cursor.execute("DISCARD TEMP")
            cursor.execute(
                """
                SELECT current_user = 'raksha_runtime' AND session_user = current_user
                    AND NOT (rolsuper OR rolbypassrls OR rolcreaterole OR rolcreatedb
                             OR rolreplication)
                    AND NOT EXISTS (
                        SELECT FROM pg_catalog.pg_auth_members WHERE member = role.oid
                    )
                    AND NOT pg_catalog.has_database_privilege(
                        pg_catalog.current_database(), 'CREATE'
                    )
                    AND EXISTS (
                        SELECT FROM pg_catalog.pg_namespace AS ns
                        WHERE ns.nspname = 'raksha_backend'
                          AND pg_catalog.has_schema_privilege(ns.oid, 'USAGE')
                    )
                    AND NOT EXISTS (
                        SELECT FROM pg_catalog.pg_namespace AS ns
                        WHERE ns.oid <> pg_catalog.pg_my_temp_schema()
                          AND NOT pg_catalog.pg_is_other_temp_schema(ns.oid)
                          AND (
                              pg_catalog.has_schema_privilege(ns.oid, 'CREATE')
                              OR (ns.nspname IN ('auth', 'raksha_private')
                                  AND pg_catalog.has_schema_privilege(ns.oid, 'USAGE'))
                          )
                    )
                    AND NOT EXISTS (
                        SELECT FROM pg_catalog.pg_class AS rel
                        JOIN pg_catalog.pg_namespace AS ns ON ns.oid = rel.relnamespace
                        WHERE ns.nspname = 'public' AND (
                            (rel.relkind IN ('r', 'p', 'v', 'm', 'f') AND (
                                pg_catalog.has_table_privilege(
                                    rel.oid, 'INSERT,SELECT,UPDATE,DELETE,TRUNCATE,'
                                        || 'REFERENCES,TRIGGER,MAINTAIN'
                                )
                                OR pg_catalog.has_any_column_privilege(
                                    rel.oid, 'SELECT,INSERT,UPDATE,REFERENCES'
                                )
                            ))
                            OR (rel.relkind = 'S' AND
                                pg_catalog.has_sequence_privilege(rel.oid, 'USAGE,SELECT,UPDATE'))
                        )
                    )
                    AND NOT EXISTS (
                        SELECT FROM pg_catalog.pg_shdepend
                        WHERE refclassid = 'pg_catalog.pg_authid'::pg_catalog.regclass
                          AND refobjid = role.oid
                          AND deptype = 'o'
                    )
                FROM pg_catalog.pg_roles AS role WHERE rolname = current_user
                """
            )
            if cursor.fetchone() != (True,):
                raise InvalidRequestError("Unsafe PostgreSQL runtime role")
        connection.commit()
    except Exception:
        connection.rollback()
        raise


def create_session_factory(engine: Engine) -> sessionmaker[Session]:
    """Use factory.begin() for a session that commits, rolls back and closes."""
    if engine.get_execution_options().get("health_probe_only"):
        raise InvalidRequestError("A dedicated runtime login is required for application sessions")
    return sessionmaker(bind=engine, expire_on_commit=False)
