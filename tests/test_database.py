from unittest.mock import MagicMock

import pytest
from sqlalchemy import Column, Integer, Table, create_engine, text
from sqlalchemy.exc import InvalidRequestError

from app.core.config import Settings
from app.database import create_database_engine, create_session_factory, verify_runtime_login
from app.models.base import Base


def test_psycopg_engine_can_be_constructed_without_connecting():
    settings = Settings(
        _env_file=None, database_url="postgresql+psycopg://tester@localhost/test_db"
    )
    engine = create_database_engine(settings)
    assert engine is not None
    try:
        assert engine.dialect.driver == "psycopg"
        assert engine.hide_parameters
        with pytest.raises(InvalidRequestError, match="dedicated runtime login"):
            create_session_factory(engine)
    finally:
        engine.dispose()


def test_engine_enforces_hostname_verified_tls(monkeypatch):
    captured = {}

    def capture_engine(url, **kwargs):
        captured.update(kwargs["connect_args"])
        return create_engine("sqlite://")

    monkeypatch.setattr("app.database.create_engine", capture_engine)
    settings = Settings(
        _env_file=None,
        database_url="postgresql+psycopg://tester@localhost/test_db?sslmode=disable",
        database_ssl_root_cert="trusted-root.crt",
    )
    create_database_engine(settings)
    assert captured["sslmode"] == "verify-full"
    assert captured["gssencmode"] == "disable"
    assert captured["sslrootcert"] == "trusted-root.crt"


def test_transaction_commits_or_rolls_back():
    engine = create_engine("sqlite://")
    try:
        with engine.begin() as connection:
            connection.execute(text("CREATE TABLE demo (value INTEGER)"))
        sessions = create_session_factory(engine)
        with sessions.begin() as session:
            session.execute(text("INSERT INTO demo VALUES (1)"))
        with pytest.raises(RuntimeError, match="abort"), sessions.begin() as session:
            session.execute(text("INSERT INTO demo VALUES (2)"))
            raise RuntimeError("abort")
        with sessions() as session:
            assert session.execute(text("SELECT value FROM demo")).scalars().all() == [1]
    finally:
        engine.dispose()


def test_runtime_credential_cannot_use_admin_or_override_role():
    for url in (
        "postgresql://postgres@localhost/test_db",
        "postgresql://raksha_runtime@localhost/test_db?user=postgres",
    ):
        settings = Settings(_env_file=None, runtime_database_url=url)
        with pytest.raises(ValueError, match="dedicated"):
            create_database_engine(settings)


def test_migration_and_legacy_urls_are_not_runtime_fallbacks_in_production():
    settings = Settings(
        _env_file=None,
        environment="production",
        migration_database_url="postgresql://raksha_migrator@localhost/test_db",
        database_url="postgresql://postgres@localhost/test_db",
    )
    assert create_database_engine(settings) is None


def test_alembic_requires_its_own_connection(monkeypatch):
    from alembic import command
    from alembic.config import Config

    monkeypatch.setenv("RAKSHA_DATABASE_URL", "postgresql://postgres@localhost/test_db")
    monkeypatch.setenv("RAKSHA_MIGRATION_DATABASE_URL", "")
    with pytest.raises(RuntimeError, match="RAKSHA_MIGRATION_DATABASE_URL"):
        command.upgrade(Config("alembic.ini"), "head", sql=True)


def test_runtime_checkout_resets_search_path_and_temporary_objects():
    connection = MagicMock()
    cursor = connection.cursor.return_value.__enter__.return_value
    cursor.fetchone.return_value = (True,)
    verify_runtime_login(connection, None, None)

    reset, cleanup, guard = (call.args[0] for call in cursor.execute.call_args_list)
    assert reset == "SET SESSION search_path = pg_catalog, pg_temp"
    assert cleanup == "DISCARD TEMP"
    assert "'TEMP'" not in guard
    assert "pg_catalog.pg_roles" in guard
    assert "pg_catalog.has_any_column_privilege" in guard
    connection.commit.assert_called_once()


def test_runtime_checkout_rejects_unsafe_role_without_committing():
    connection = MagicMock()
    connection.cursor.return_value.__enter__.return_value.fetchone.return_value = (False,)
    with pytest.raises(InvalidRequestError, match="Unsafe PostgreSQL runtime role"):
        verify_runtime_login(connection, None, None)
    connection.commit.assert_not_called()
    connection.rollback.assert_called_once()


def test_backend_metadata_schema_qualifies_tables_by_default():
    table = Table("schema_check", Base.metadata, Column("id", Integer, primary_key=True))
    try:
        assert table.fullname == "raksha_backend.schema_check"
    finally:
        Base.metadata.remove(table)
