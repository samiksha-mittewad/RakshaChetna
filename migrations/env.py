from alembic import context
from sqlalchemy import text

from app.core.config import Settings
from app.database import BACKEND_SCHEMA, MIGRATION_ROLE, create_postgres_engine, require_login
from app.models import community, incident, push


def include_name(name, type_, parent_names):
    if type_ == "schema":
        return name == BACKEND_SCHEMA
    if type_ == "table":
        return parent_names["schema_name"] == BACKEND_SCHEMA
    return True


def include_object(object_, name, type_, reflected, compare_to):
    return type_ != "table" or (object_.schema == BACKEND_SCHEMA and name != "alembic_version")


def run_migrations() -> None:
    settings = context.config.attributes.get("settings")
    if settings is None:
        settings = Settings()
    url = settings.migration_database_url
    if url is None:
        raise RuntimeError("RAKSHA_MIGRATION_DATABASE_URL is required for Alembic")

    require_login(url, MIGRATION_ROLE)
    metadata = incident.Incident.metadata
    assert community.Profile.metadata is push.PushDevice.metadata is metadata
    if any(table.schema != BACKEND_SCHEMA for table in metadata.tables.values()):
        raise RuntimeError("Alembic metadata contains a table outside raksha_backend")
    options = {
        "target_metadata": metadata,
        "include_schemas": True,
        "include_name": include_name,
        "include_object": include_object,
        "version_table_schema": BACKEND_SCHEMA,
    }

    if context.is_offline_mode():
        context.configure(dialect_name="postgresql", literal_binds=True, **options)
        with context.begin_transaction():
            context.run_migrations()
        return

    engine = create_postgres_engine(url, settings.database_ssl_root_cert)
    try:
        with engine.begin() as connection:
            connection.exec_driver_sql("SET LOCAL search_path = pg_catalog, pg_temp")
            permitted = connection.execute(
                text("""
                    SELECT session_user = :role AND current_user = :role
                        AND NOT (rolsuper OR rolbypassrls OR rolcreaterole OR rolcreatedb
                                 OR rolreplication)
                        AND NOT EXISTS (SELECT FROM pg_auth_members WHERE member = pg_roles.oid)
                        AND NOT has_database_privilege(current_database(), 'CREATE')
                        AND NOT EXISTS (
                            SELECT FROM pg_namespace WHERE nspname <> :schema
                                AND has_schema_privilege(pg_namespace.oid, 'CREATE')
                        )
                        AND EXISTS (
                            SELECT FROM pg_namespace WHERE nspname = :schema
                                AND nspowner = pg_roles.oid
                        )
                    FROM pg_roles WHERE rolname = current_user
                """),
                {"role": MIGRATION_ROLE, "schema": BACKEND_SCHEMA},
            ).scalar_one()
            if not permitted:
                raise RuntimeError("Expected the restricted owner of the raksha_backend schema")
            context.configure(connection=connection, **options)
            with context.begin_transaction():
                context.run_migrations()
    finally:
        engine.dispose()


run_migrations()
