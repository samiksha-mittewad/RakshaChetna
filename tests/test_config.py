import pytest
from pydantic import ValidationError

from app.core.config import Settings


def test_defaults_support_credential_free_startup():
    settings = Settings(_env_file=None)
    assert settings.environment == "local"
    assert settings.database_url is None
    assert settings.cors_origins == []


def test_environment_template_is_safe_to_copy():
    settings = Settings(_env_file=".env.example")
    assert settings.database_url is None
    assert settings.database_ssl_root_cert is None
    assert settings.supabase_url is None
    assert settings.jwt_issuer is None
    assert settings.jwt_audience is None


def test_settings_load_with_prefix_and_mask_password(monkeypatch):
    monkeypatch.setenv(
        "RAKSHA_DATABASE_URL", "postgresql+psycopg://tester:fake-password@localhost/test_db"
    )
    monkeypatch.setenv("RAKSHA_SUPABASE_URL", "https://example.invalid")
    monkeypatch.setenv("RAKSHA_JWT_ISSUER", "https://example.invalid/auth/v1")
    monkeypatch.setenv("RAKSHA_JWT_AUDIENCE", "authenticated")
    monkeypatch.setenv("RAKSHA_CORS_ORIGINS", '["http://localhost:3000"]')
    settings = Settings(_env_file=None)
    assert settings.database_url is not None
    assert str(settings.supabase_url) == "https://example.invalid/"
    assert str(settings.jwt_issuer) == "https://example.invalid/auth/v1"
    assert settings.jwt_audience == "authenticated"
    assert settings.cors_origins == ["http://localhost:3000"]
    assert "fake-password" not in repr(settings)
    assert "fake-password" not in settings.model_dump_json()


def test_standard_database_url_selects_psycopg(monkeypatch):
    monkeypatch.setenv("DATABASE_URL", "postgresql://tester:p%40ss@localhost/test_db")
    settings = Settings(_env_file=None)
    assert settings.database_url is not None
    assert (
        settings.database_url.get_secret_value()
        == "postgresql+psycopg://tester:p%40ss@localhost/test_db"
    )


@pytest.mark.parametrize(
    "database_url",
    [
        "fake-password",
        "mysql://tester:fake-password@localhost/test_db",
        "postgresql+psycopg://tester:fake-password@localhost:notaport/test_db",
    ],
)
def test_invalid_database_url_has_safe_validation_error(database_url):
    with pytest.raises(ValidationError, match="Expected postgresql") as error:
        Settings(_env_file=None, database_url=database_url)
    assert "fake-password" not in str(error.value)


@pytest.mark.parametrize(
    "kwargs",
    [
        {"environment": "other"},
        {"log_level": "verbose"},
        {"supabase_url": "invalid"},
        {"jwt_issuer": "invalid"},
        {"cors_origins": ["*"]},
        {"cors_origins": ["https://example.invalid/path"]},
    ],
)
def test_invalid_settings_are_rejected(kwargs):
    with pytest.raises(ValidationError):
        Settings(_env_file=None, **kwargs)
