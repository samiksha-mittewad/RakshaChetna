"""Set only the two approved hosted role passwords using private local prompts."""

import re
import subprocess
import sys
from pathlib import Path

from sqlalchemy.engine import make_url

from app.core.config import Settings
from scripts.verify_live_auth import private_input

ROLES = (
    ("raksha_runtime", ".env.runtime", "RAKSHA_RUNTIME_DATABASE_URL"),
    ("raksha_migrator", ".env.migration", "RAKSHA_MIGRATION_DATABASE_URL"),
)


def main() -> bool:
    if not sys.stdin.isatty():
        print("Run in a private interactive Windows terminal.")
        return False
    if subprocess.check_output(["git", "branch", "--show-current"], text=True).strip() != "backend":
        print("Expected the backend branch.")
        return False
    if any(Path(file).exists() for _, file, _ in ROLES):
        print("A dedicated credential file already exists. Stop and review before retrying.")
        return False

    settings = Settings()
    if settings.database_url is None or settings.database_ssl_root_cert is None:
        return False
    url = make_url(settings.database_url.get_secret_value())
    username = url.username or ""
    host = url.host or ""
    if not (
        re.fullmatch(r"postgres[.][a-z0-9]{20}", username)
        and re.fullmatch(r"[a-z0-9-]+[.]pooler[.]supabase[.]com", host)
        and url.port == 5432
        and url.database == "postgres"
        and url.password
    ):
        return False
    if (
        input("Confirm the approved existing Supabase project reference: ")
        != username.split(".")[1]
    ):
        print("Project confirmation did not match.")
        return False
    ca = Path(settings.database_ssl_root_cert).resolve(strict=True)

    passwords = {}
    for role, _, _ in ROLES:
        password = private_input(f"New {role} password: ")
        if len(password) < 16 or password != private_input(f"Repeat {role} password: "):
            print("Passwords must match and be at least 16 characters.")
            return False
        passwords[role] = password
    if len(set(passwords.values())) != len(ROLES):
        print("Use a distinct password for each role.")
        return False

    for role, file, field in ROLES:
        password = passwords[role]
        lines = [url.password, password, password]
        if any("\r" in line or "\n" in line for line in lines):
            return False
        prompt = subprocess.run(
            [
                "docker",
                "run",
                "--rm",
                "-i",
                "--mount",
                f"type=bind,source={ca},target=/ca.crt,readonly",
                "postgres:17-alpine",
                "sh",
                "-c",
                'IFS= read -r PGPASSWORD || exit 2; export PGPASSWORD; exec psql "$@"',
                "psql",
                "-X",
                "-w",
                "-v",
                "ON_ERROR_STOP=1",
                "-d",
                f"host={host} port=5432 user={username} dbname=postgres "
                "sslmode=verify-full sslrootcert=/ca.crt gssencmode=disable connect_timeout=8",
                "-c",
                rf"\password {role}",
            ],
            input=("\n".join(lines) + "\n").encode(),
            capture_output=True,
            timeout=90,
            check=False,
        )
        if prompt.returncode or b"WARNING:" in prompt.stderr:
            print(f"{role} password setup returned an unexpected result. Stop and report failure.")
            return False

        dedicated_url = url.set(
            username=f"{role}.{username.split('.')[1]}", password=password, query={}
        ).render_as_string(hide_password=False)
        with Path(file).open("x", encoding="utf-8") as output:
            output.write(f"{field}={dedicated_url}\n")
        print(f"{role} password configured.")
    return True


if __name__ == "__main__":
    try:
        success = main()
    except Exception, KeyboardInterrupt:
        print(
            "Password setup stopped. Details were suppressed. Report the failure before retrying."
        )
        success = False
    raise SystemExit(0 if success else 1)
