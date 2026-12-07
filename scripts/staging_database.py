"""Operate on a separately configured Supabase staging project."""

import argparse
import getpass
import os
import re
import shutil
import subprocess
import sys
import warnings
from pathlib import Path

from alembic import command
from alembic.config import Config
from dotenv import dotenv_values
from sqlalchemy.engine import URL, make_url

from app.core.config import Settings
from app.database import create_database_engine
from app.services.health import database_is_ready

ROOT = Path(__file__).resolve().parents[1]
ACTIONS = {
    "preflight": ["-f", "/rehearsal/staging_preflight.sql"],
    "provision": ["-f", "/rehearsal/provision_backend.sql"],
    "passwords": ["-c", r"\password raksha_migrator", "-c", r"\password raksha_runtime"],
    "verify": ["-f", "/rehearsal/verify_backend.sql"],
}
REF_PATTERN = r"[a-z0-9]{20}"


def existing_project_refs() -> set[str]:
    settings = Settings()
    local = dotenv_values(ROOT / ".env", interpolate=False)
    refs = set()
    if settings.supabase_url:
        host = settings.supabase_url.host or ""
        if host.endswith(".supabase.co"):
            refs.add(host.split(".")[0])
    local_origin = local.get("RAKSHA_SUPABASE_URL") or ""
    match = re.fullmatch(r"https://([a-z0-9]{20})[.]supabase[.]co/?", local_origin)
    if match:
        refs.add(match[1])
    urls = [
        secret.get_secret_value()
        for secret in (
            settings.database_url,
            settings.runtime_database_url,
            settings.migration_database_url,
        )
        if secret
    ]
    for key in (
        "RAKSHA_DATABASE_URL",
        "DATABASE_URL",
        "RAKSHA_RUNTIME_DATABASE_URL",
        "RAKSHA_MIGRATION_DATABASE_URL",
    ):
        if local.get(key):
            urls.append(local[key])
    for value in urls:
        url = make_url(value)
        host = url.host or ""
        if host.endswith(".pooler.supabase.com"):
            refs.add((url.username or "").rsplit(".", 1)[-1])
        elif host.endswith(".supabase.co"):
            refs.add(host.removesuffix(".supabase.co").removeprefix("db."))
    return {ref for ref in refs if re.fullmatch(REF_PATTERN, ref)}


def staging_target() -> tuple[str, str, Path]:
    values = dotenv_values(ROOT / ".env.staging", interpolate=False)
    ref = (values.get("STAGING_PROJECT_REF") or "").strip()
    host = (values.get("STAGING_POOLER_HOST") or "").strip()
    if not re.fullmatch(REF_PATTERN, ref):
        raise ValueError("Set the staging project reference in .env.staging")
    if not re.fullmatch(r"[a-z0-9-]+\.pooler\.supabase\.com", host):
        raise ValueError("Set the Session pooler hostname copied from the staging Connect panel")
    existing = existing_project_refs()
    if not existing or ref in existing:
        raise ValueError("Cannot establish a target distinct from the existing project")
    certificate = (ROOT / (values.get("STAGING_CA_FILE") or "")).resolve()
    if (
        certificate.parent != ROOT / ".certs"
        or not re.fullmatch(r"[a-zA-Z0-9_.-]+", certificate.name)
        or not certificate.is_file()
    ):
        raise ValueError("Put the staging CA file directly under .certs and configure its path")
    return ref, host, certificate


def run_psql(action: str, ref: str, host: str, cert: Path) -> bool:
    native = shutil.which("psql")
    ca_path = str(cert) if native else "/staging-root.crt"
    connection = (
        f"host={host} port=5432 dbname=postgres user=postgres.{ref} "
        f"sslmode=verify-full sslrootcert='{ca_path.replace(chr(92), '/')}' connect_timeout=8"
    )
    args = ["-X", "-W", "-v", "ON_ERROR_STOP=1", "-d", connection, *ACTIONS[action]]
    if native:
        args = [native, *(arg.replace("/rehearsal/", "db/") for arg in args)]
    else:
        args = [
            "docker",
            "run",
            "--rm",
            "-it",
            "--mount",
            f"type=bind,source={ROOT / 'db'},target=/rehearsal,readonly",
            "--mount",
            f"type=bind,source={cert},target=/staging-root.crt,readonly",
            "postgres:17-alpine",
            "psql",
            *args,
        ]
    env = {key: value for key, value in os.environ.items() if not key.upper().startswith("PG")}
    return subprocess.run(args, cwd=ROOT, env=env, check=False).returncode == 0


def verify_or_migrate(action: str, ref: str, host: str, cert: Path) -> bool:
    role = "raksha_runtime" if action == "readiness" else "raksha_migrator"
    with warnings.catch_warnings():
        warnings.simplefilter("error", getpass.GetPassWarning)
        password = "" if action == "plan" else getpass.getpass(f"Staging {role} password: ")
    url = URL.create(
        "postgresql+psycopg",
        username=f"{role}.{ref}",
        password=password,
        host=host,
        port=5432,
        database="postgres",
    ).render_as_string(hide_password=False)
    settings = Settings(
        _env_file=None,
        environment="staging",
        database_url=None,
        database_ssl_root_cert=str(cert),
        runtime_database_url=url if action == "readiness" else None,
        migration_database_url=url if action != "readiness" else None,
    )
    if action == "readiness":
        engine = create_database_engine(settings)
        if engine is None:
            return False
        try:
            ready = database_is_ready(engine)
            print(f"Staging runtime readiness: {'passed' if ready else 'failed'}")
            return ready
        finally:
            engine.dispose()
    config = Config(str(ROOT / "alembic.ini"))
    config.attributes["settings"] = settings
    if action == "downgrade":
        command.downgrade(config, "base")
    elif action == "check":
        command.check(config)
    else:
        command.upgrade(config, "head", sql=action == "plan")
    return True


def main() -> bool:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "action", choices=[*ACTIONS, "plan", "upgrade", "check", "readiness", "downgrade"]
    )
    action = parser.parse_args().action
    branch = subprocess.check_output(
        ["git", "branch", "--show-current"], cwd=ROOT, text=True
    ).strip()
    if branch != "backend":
        print("Switch to the backend branch before running the staging workflow.")
        return False
    ref, host, cert = staging_target()
    if action != "plan" and not sys.stdin.isatty():
        print("Use a private interactive Windows terminal.")
        return False
    if action in {"provision", "passwords", "upgrade", "downgrade"}:
        if input("Confirm the staging project reference: ").strip() != ref:
            print("Staging confirmation did not match.")
            return False
    if action in ACTIONS:
        return run_psql(action, ref, host, cert)
    return verify_or_migrate(action, ref, host, cert)


if __name__ == "__main__":
    try:
        result = main()
    except ValueError:
        print("Staging operation stopped (invalid configuration). Check the staging inputs.")
        result = False
    except (Exception, KeyboardInterrupt) as exc:
        print(f"Staging operation stopped ({type(exc).__name__}). Check the staging inputs.")
        result = False
    raise SystemExit(0 if result else 1)
