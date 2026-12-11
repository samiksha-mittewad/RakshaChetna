from typing import Literal
from urllib.parse import urlsplit
from uuid import UUID

from pydantic import AliasChoices, Field, HttpUrl, SecretStr, field_validator
from pydantic_settings import BaseSettings, SettingsConfigDict
from sqlalchemy.engine import make_url
from sqlalchemy.exc import ArgumentError


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_prefix="RAKSHA_",
        env_file=".env",
        env_file_encoding="utf-8",
        hide_input_in_errors=True,
        validate_by_name=True,
    )

    firebase_service_account_json: SecretStr | None = Field(
        default=None, validation_alias="FIREBASE_SERVICE_ACCOUNT_JSON"
    )
    environment: Literal["local", "test", "staging", "production"] = "local"
    log_level: Literal["DEBUG", "INFO", "WARNING", "ERROR", "CRITICAL"] = "INFO"
    database_url: SecretStr | None = Field(
        default=None, validation_alias=AliasChoices("RAKSHA_DATABASE_URL", "DATABASE_URL")
    )
    database_ssl_root_cert: str | None = None
    runtime_database_url: SecretStr | None = None
    migration_database_url: SecretStr | None = None
    supabase_url: HttpUrl | None = None
    supabase_publishable_key: SecretStr | None = None
    jwt_issuer: HttpUrl | None = None
    jwt_audience: str | None = None
    cors_origins: list[str] = Field(default_factory=list)
    admin_user_ids: frozenset[UUID] = Field(default_factory=frozenset)
    community_coverage_name: str = Field(default="Bibvewadi pilot", min_length=1, max_length=120)
    # A pilot grid envelope, not an official boundary.
    community_bounds: tuple[float, float, float, float] = (18.45, 73.84, 18.49, 73.89)

    @field_validator("community_bounds")
    @classmethod
    def validate_community_bounds(cls, value):
        south, west, north, east = value
        if not (-90 <= south < north <= 90 and -180 <= west < east <= 180):
            raise ValueError("Expected south, west, north, east bounds")
        if (north - south) > 1 or (east - west) > 1:
            raise ValueError("Community coverage must be at most one degree wide and tall")
        if any(abs(coordinate * 100 - round(coordinate * 100)) > 1e-8 for coordinate in value):
            raise ValueError("Community bounds must align to the 0.01-degree grid")
        return value

    @field_validator(
        "database_url",
        "runtime_database_url",
        "migration_database_url",
        "database_ssl_root_cert",
        "supabase_url",
        "supabase_publishable_key",
        "jwt_issuer",
        "jwt_audience",
        mode="before",
    )
    @classmethod
    def empty_as_none(cls, value: object) -> object:
        return None if isinstance(value, str) and not value.strip() else value

    @field_validator("supabase_url")
    @classmethod
    def validate_auth_url(cls, value: HttpUrl | None) -> HttpUrl | None:
        if value is not None and (
            value.scheme != "https"
            or value.username is not None
            or value.path not in (None, "/")
            or value.query
            or value.fragment
        ):
            raise ValueError("Expected an HTTPS Supabase project origin")
        return value

    @field_validator("supabase_publishable_key")
    @classmethod
    def validate_publishable_key(cls, value: SecretStr | None) -> SecretStr | None:
        if value is not None and not value.get_secret_value().startswith("sb_publishable_"):
            raise ValueError("Expected a Supabase publishable key")
        return value

    @field_validator("database_url", "runtime_database_url", "migration_database_url")
    @classmethod
    def validate_database_url(cls, value: SecretStr | None) -> SecretStr | None:
        if value is None:
            return None
        try:
            url = make_url(value.get_secret_value())
            valid = (
                url.drivername in {"postgresql", "postgresql+psycopg"} and url.host and url.database
            )
            if url.port is not None and not 1 <= url.port <= 65535:
                valid = False
        except ArgumentError, ValueError:
            valid = False
        if not valid:
            raise ValueError("Expected postgresql+psycopg with a host and database name")
        if url.drivername == "postgresql":
            return SecretStr(url.set(drivername="postgresql+psycopg").render_as_string(False))
        return value

    @field_validator("cors_origins")
    @classmethod
    def validate_cors_origins(cls, origins: list[str]) -> list[str]:
        for origin in origins:
            url = urlsplit(origin)
            if (
                url.scheme not in {"http", "https"}
                or not url.hostname
                or url.username is not None
                or origin != f"{url.scheme}://{url.netloc}"
                or any(char.isspace() for char in origin)
            ):
                raise ValueError("Expected an explicit HTTP(S) origin without a path")
            _ = url.port
        return origins
