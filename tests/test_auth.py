import json
from time import time
from uuid import uuid4

import httpx
import jwt
import pytest
from cryptography.hazmat.primitives.asymmetric import ec
from httpx import ASGITransport, AsyncClient

from app.core.config import Settings
from app.main import create_app
from app.services import supabase_auth as module
from app.services.auth import AuthUnavailable, InvalidToken
from app.services.supabase_auth import SupabaseAuth

ORIGIN = "https://auth.example.invalid"
ISSUER = ORIGIN + "/auth/v1"
USER = uuid4()


def claims(**changes):
    return {
        "iss": ISSUER,
        "aud": "authenticated",
        "exp": int(time()) + 300,
        "sub": str(USER),
        "role": "authenticated",
        **changes,
    }


def signing_key():
    return ec.generate_private_key(ec.SECP256R1())


def jwk(key, kid="current"):
    return {
        **json.loads(jwt.algorithms.ECAlgorithm.to_jwk(key.public_key())),
        "alg": "ES256",
        "kid": kid,
        "use": "sig",
    }


def sign(key, kid="current", **changes):
    return jwt.encode(claims(**changes), key, algorithm="ES256", headers={"kid": kid})


@pytest.fixture
def setup():
    key = signing_key()
    state = {"keys": [jwk(key)], "calls": [], "status": 200}

    def handler(request):
        state["calls"].append(request)
        if request.url.path.endswith("/user"):
            return httpx.Response(state["status"], json={"id": str(USER), "role": "authenticated"})
        return httpx.Response(state["status"], json={"keys": state["keys"]})

    with httpx.Client(transport=httpx.MockTransport(handler)) as client:
        yield (
            SupabaseAuth(ORIGIN, ISSUER, "authenticated", client, "sb_publishable_fake"),
            key,
            state,
        )


def test_jwks_cache_and_rotation(setup, monkeypatch):
    provider, key, state = setup
    clock = [100.0]
    monkeypatch.setattr(module, "monotonic", lambda: clock[0])
    assert provider.verify(sign(key)).user_id == USER
    assert provider.verify(sign(key)).user_id == USER
    rotated = signing_key()
    state["keys"] = [jwk(rotated, "rotated")]
    with pytest.raises(InvalidToken):
        provider.verify(sign(rotated, "rotated"))
    assert len(state["calls"]) == 1
    clock[0] += module.REFRESH_INTERVAL
    assert provider.verify(sign(rotated, "rotated")).user_id == USER
    with pytest.raises(InvalidToken):
        provider.verify(sign(key))
    clock[0] += module.CACHE_TTL
    state["status"] = 503
    for _ in range(2):
        with pytest.raises(AuthUnavailable):
            provider.verify(sign(rotated, "rotated"))
    assert len(state["calls"]) == 3


@pytest.mark.parametrize(
    "changes",
    [
        {"exp": 1},
        {"iss": "https://wrong.invalid"},
        {"aud": "wrong"},
        {"role": "anon"},
        {"role": "service_role"},
        {"is_anonymous": True},
        {"sub": "invalid"},
    ],
)
def test_invalid_claims(setup, changes):
    provider, key, _ = setup
    with pytest.raises(InvalidToken):
        provider.verify(sign(key, **changes))


def test_bad_signature_and_unsupported_algorithm(setup):
    provider, _, state = setup
    with pytest.raises(InvalidToken):
        provider.verify(jwt.encode(claims(), None, algorithm="none"))
    assert state["calls"] == []
    with pytest.raises(InvalidToken):
        provider.verify(sign(signing_key()))


def test_legacy_requires_successful_supabase_verification(setup):
    provider, _, state = setup
    legacy = jwt.encode(claims(), "x" * 32, algorithm="HS256")
    assert provider.verify(legacy).user_id == USER
    request = state["calls"][-1]
    assert request.url.path == "/auth/v1/user"
    assert request.headers["authorization"] == f"Bearer {legacy}"
    assert request.headers["apikey"] == "sb_publishable_fake"
    for changes in ({"sub": str(uuid4())}, {"role": "service_role"}, {"exp": 1}, {"aud": "bad"}):
        with pytest.raises(InvalidToken):
            provider.verify(jwt.encode(claims(**changes), "x" * 32, algorithm="HS256"))
    state["status"] = 401
    with pytest.raises(InvalidToken):
        provider.verify(legacy)
    state["status"] = 503
    with pytest.raises(AuthUnavailable):
        provider.verify(legacy)


@pytest.fixture
def anyio_backend():
    return "asyncio"


@pytest.mark.anyio
async def test_protected_endpoint(setup):
    provider, key, state = setup
    app = create_app(Settings(_env_file=None))
    async with (
        app.router.lifespan_context(app),
        AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client,
    ):
        app.state.auth_provider = provider
        for header in ("", "Basic something", "Bearer", "Bearer invalid", "Bearer two tokens"):
            response = await client.get("/api/v1/auth/me", headers={"Authorization": header})
            assert response.status_code == 401
            assert response.headers["www-authenticate"] == "Bearer"
            assert response.json() == {"detail": "Invalid or missing credentials"}
        state["status"] = 503
        response = await client.get(
            "/api/v1/auth/me", headers={"Authorization": f"Bearer {sign(key)}"}
        )
        assert response.status_code == 503
        assert response.json() == {"detail": "Authentication temporarily unavailable"}
        state["status"] = 200
        provider._next_refresh = 0
        response = await client.get(
            "/api/v1/auth/me", headers={"Authorization": f"Bearer {sign(key)}"}
        )
        assert response.status_code == 200
        assert response.json() == {"user_id": str(USER)}
        assert response.headers["cache-control"] == "no-store"


def test_configured_issuer_must_match_exactly(setup):
    _, key, _ = setup
    transport = httpx.MockTransport(lambda request: httpx.Response(200, json={"keys": [jwk(key)]}))
    with httpx.Client(transport=transport) as client:
        token = sign(key)
        mismatched = SupabaseAuth(ORIGIN, ISSUER + "/", "authenticated", client)
        with pytest.raises(InvalidToken) as error:
            mismatched.verify(token)
        assert error.value.reason == "issuer_mismatch"
        assert token not in str(error.value)
        assert SupabaseAuth(ORIGIN, ISSUER, "authenticated", client).verify(token).user_id == USER


def test_live_script_passes_prompted_key_to_legacy_adapter(monkeypatch, capsys):
    from scripts import verify_live_auth

    key = "sb_publishable_fixture"
    token = jwt.encode(claims(), "x" * 32, algorithm="HS256")
    received = []

    def handle(request):
        received.append(request)
        return httpx.Response(200, json={"id": str(USER), "role": "authenticated"})

    upstream = httpx.Client(transport=httpx.MockTransport(handle))
    monkeypatch.setattr("app.main.httpx.Client", lambda **kwargs: upstream)
    monkeypatch.setattr(verify_live_auth, "private_input", lambda label: key)
    settings = Settings(
        _env_file=None, supabase_url=ORIGIN, jwt_issuer=ISSUER, jwt_audience="authenticated"
    )
    assert verify_live_auth.verify_identity(settings, token, USER)
    assert len(received) == 1
    assert received[0].url.path == "/auth/v1/user"
    assert received[0].headers["apikey"] == key
    assert received[0].headers["authorization"] == f"Bearer {token}"
    output = capsys.readouterr().out
    assert "Verified signing algorithm: HS256" in output
    assert "UUID match: True" in output
    assert all(value not in output for value in (key, token, str(USER)))
