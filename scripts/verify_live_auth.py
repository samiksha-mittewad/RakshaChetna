"""Verify Phase 8.5.3. Run this from a private local PowerShell terminal."""

import argparse
import getpass
import logging
import sys
import warnings
from urllib.parse import urlsplit
from uuid import UUID

import httpx
import jwt
from fastapi.testclient import TestClient
from pydantic import SecretStr

from app.core.config import Settings
from app.main import create_app


def private_input(label: str) -> str:
    with warnings.catch_warnings():
        warnings.simplefilter("error", getpass.GetPassWarning)
        return getpass.getpass(label)


def smoke_client(settings: Settings, backend_url: str | None):
    if backend_url is None:
        return TestClient(create_app(settings), raise_server_exceptions=False)
    url = urlsplit(backend_url)
    if (
        url.scheme != "https"
        or not (url.hostname or "").endswith(".onrender.com")
        or url.username is not None
        or url.port not in (None, 443)
        or url.path not in ("", "/")
        or url.query
        or url.fragment
    ):
        raise ValueError("Expected an HTTPS Render service origin")
    return httpx.Client(base_url=backend_url, timeout=90, follow_redirects=False, trust_env=False)


def main() -> bool:
    parser = argparse.ArgumentParser()
    parser.add_argument("--checks-only", action="store_true")
    parser.add_argument("--existing-token", action="store_true")
    parser.add_argument("--incident-read", action="store_true")
    parser.add_argument("--collective-read", choices=("user", "admin", "responder"))
    parser.add_argument("--phase1-read", action="store_true")
    parser.add_argument("--backend-url")
    args = parser.parse_args()
    if args.collective_read and (args.checks_only or not args.backend_url):
        parser.error("--collective-read requires --backend-url and an authenticated account")
    if args.phase1_read and not args.collective_read:
        parser.error("--phase1-read requires --collective-read")
    logger = logging.getLogger("rakshachetna.auth")
    logger.addHandler(logging.StreamHandler())
    logger.setLevel(logging.DEBUG)
    logger.propagate = False
    logging.getLogger("httpx").disabled = True
    settings = Settings()
    with smoke_client(settings, args.backend_url) as api:
        checks = [
            ("Liveness", api.get("/api/v1/health").status_code, 200),
            ("Database readiness", api.get("/api/v1/health/db").status_code, 200),
            ("Missing credentials", api.get("/api/v1/auth/me").status_code, 401),
            (
                "Invalid credentials",
                api.get(
                    "/api/v1/auth/me", headers={"Authorization": "Bearer invalid.test.token"}
                ).status_code,
                401,
            ),
        ]
        for label, status, _ in checks:
            print(f"{label}: HTTP {status}")
        passed = all(status == expected for _, status, expected in checks)
        if args.checks_only:
            return passed
        if not sys.stdin.isatty():
            print("Open a private interactive PowerShell terminal for the credential step.")
            return False
    if args.existing_token:
        expected_user = UUID(private_input("Authorized account UUID: ").strip())
        token = private_input("Supabase user access token: ").strip()
    else:
        if not settings.supabase_url:
            print("Configure the Supabase HTTPS project origin first.")
            return False
        settings = settings_with_publishable_key(settings)
        publishable = settings.supabase_publishable_key.get_secret_value()
        email = private_input("Existing test account email: ")
        password = private_input("Existing test account password: ")
        with httpx.Client(timeout=10, trust_env=False, follow_redirects=False) as auth:
            session = auth.post(
                str(settings.supabase_url).rstrip("/") + "/auth/v1/token",
                params={"grant_type": "password"},
                headers={"apikey": publishable},
                json={"email": email, "password": password},
            )
        del email, password
        print(f"Supabase sign-in: HTTP {session.status_code}")
        if session.status_code != 200:
            return False
        payload = session.json()
        token = payload["access_token"]
        expected_user = UUID(payload["user"]["id"])
        del payload, session

    return (
        verify_identity(
            settings,
            token,
            expected_user,
            incident_read=args.incident_read,
            collective_read=args.collective_read,
            phase1_read=args.phase1_read,
            backend_url=args.backend_url,
        )
        and passed
    )


def settings_with_publishable_key(settings: Settings) -> Settings:
    if settings.supabase_publishable_key is not None:
        return settings
    publishable = private_input("Publishable API key: ").strip()
    if not publishable.startswith("sb_publishable_"):
        raise ValueError("Expected a Supabase publishable key")
    return settings.model_copy(update={"supabase_publishable_key": SecretStr(publishable)})


def verify_identity(
    settings: Settings,
    token: str,
    expected_user: UUID,
    *,
    incident_read: bool = False,
    collective_read: str | None = None,
    phase1_read: bool = False,
    backend_url: str | None = None,
) -> bool:
    algorithm = jwt.get_unverified_header(token).get("alg")
    if algorithm in ("ES256", "RS256", "HS256"):
        print(f"Presented JWT signing algorithm: {algorithm}")
    else:
        print("Presented JWT signing algorithm: unsupported")
    if algorithm == "HS256" and backend_url is None:
        settings = settings_with_publishable_key(settings)
    headers = {"Authorization": f"Bearer {token}"}
    with smoke_client(settings, backend_url) as api:
        response = api.get("/api/v1/auth/me", headers=headers)
        print(f"Verified identity endpoint: HTTP {response.status_code}")
        if response.status_code != 200:
            return False
        match = UUID(response.json()["user_id"]) == expected_user
        print(f"Verified signing algorithm: {algorithm}")
        print(f"UUID match: {match}")
        if not match:
            return False
        if incident_read:
            for suffix in ("?limit=1", "/report", "/heat-map"):
                response = api.get(f"/api/v1/incidents{suffix}", headers=headers)
                print(f"Incident read {suffix}: HTTP {response.status_code}")
                if response.status_code != 200:
                    return False
        if collective_read:
            return verify_collective_reads(api, headers, collective_read, phase1_read=phase1_read)
    return True


def verify_collective_reads(
    api, headers: dict[str, str], account_type: str, *, phase1_read: bool = False
) -> bool:
    checks = {
        "/auth/verification": 200,
        "/profile": 200,
        "/roles/me": 200,
        "/roles/applications": 200,
        "/assistance/requests?limit=1": 200,
        "/assistance/inbox?limit=1": 200 if account_type == "responder" else 403,
        "/community/reports?limit=1": 200,
        "/community/heat-map": 200,
        "/community/area-risk?latitude=18.47&longitude=73.87": 200,
        "/admin/role-applications?limit=1": 200 if account_type == "admin" else 403,
        "/admin/community/reports?limit=1": 200 if account_type == "admin" else 403,
    }
    if phase1_read:
        checks["/community/infrastructure"] = 200
    passed = True
    for path, expected in checks.items():
        status = api.get(f"/api/v1{path}").status_code
        print(f"Anonymous {path}: HTTP {status} (expected 401)")
        passed &= status == 401
        response = api.get(f"/api/v1{path}", headers=headers)
        print(f"Authenticated {path}: HTTP {response.status_code} (expected {expected})")
        passed &= response.status_code == expected
        if phase1_read and response.status_code == 200:
            if path.startswith("/community/area-risk?"):
                cell = response.json()
                valid = (
                    cell.get("contextual_only") is True
                    and cell.get("geometry", {}).get("type") == "Polygon"
                    and cell.get("observation_count_band") in {"threshold_met", "undisclosed"}
                    and bool(cell.get("explanation"))
                )
                print(f"Phase 1 area-risk contract: {valid}")
                passed &= valid
            if path == "/community/infrastructure":
                layer = response.json()
                valid = (
                    layer.get("status") == "available"
                    and layer.get("attribution") == "\u00a9 OpenStreetMap contributors"
                    and bool(layer.get("features"))
                )
                print(f"Attributed infrastructure snapshot available: {valid}")
                passed &= valid
        if path == "/roles/me" and response.status_code == 200:
            roles = response.json()["roles"]
            matches = "USER" in roles and ("ADMIN" in roles) == (account_type == "admin")
            print(f"Expected USER and administrator membership: {matches}")
            passed &= matches
    return passed


if __name__ == "__main__":
    try:
        success = main()
    except Exception, KeyboardInterrupt:
        print("Verification stopped. Credential and provider details are suppressed.")
        success = False
    raise SystemExit(0 if success else 1)
