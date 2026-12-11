import asyncio
import hashlib
import os
from datetime import UTC, datetime
from uuid import uuid4

import pytest
from httpx import ASGITransport, AsyncClient
from sqlalchemy.engine import make_url
from sqlalchemy.exc import IntegrityError, ProgrammingError

from app.api.incident_dependencies import UserRateLimit
from app.core.config import Settings
from app.main import create_app
from app.schemas.incident import EvidenceInput
from app.services.auth import InvalidToken, VerifiedUser
from app.services.incidents import payload_hash

PATH = "/api/v1/incidents"
FIRST, SECOND = uuid4(), uuid4()
AUTH = {"Authorization": "Bearer first"}
OTHER = {"Authorization": "Bearer second"}


class TestIdentityProvider:
    __test__ = False

    def verify(self, token):
        if token not in {"first", "second"}:
            raise InvalidToken
        return VerifiedUser(FIRST if token == "first" else SECOND)


@pytest.fixture
def anyio_backend():
    return "asyncio"


def incident(**updates):
    return {
        "id": str(uuid4()),
        "occurred_at": datetime.now(UTC).isoformat(),
        "risk_level": "high",
        **updates,
    }


@pytest.mark.anyio
async def test_incident_endpoint_requires_auth_and_sanitizes_input():
    app = create_app(Settings(_env_file=None))
    async with (
        app.router.lifespan_context(app),
        AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client,
    ):
        app.state.auth_provider = TestIdentityProvider()
        response = await client.get(PATH)
        assert response.status_code == 401
        assert response.headers["cache-control"] == "no-store"
        assert (await client.get(PATH, headers=AUTH)).status_code == 503
        response = await client.post(PATH, content=b"x" * 16_385, headers=AUTH)
        assert response.status_code == 413
        app.state.incident_rate_limit = UserRateLimit(limit=1)
        assert (await client.get(PATH, headers=AUTH)).status_code == 503
        response = await client.get(PATH, headers=AUTH)
        assert response.status_code == 429
        assert response.headers["retry-after"] == "60"


@pytest.fixture
async def api():
    target = os.getenv("TEST_RAKSHA_PG_RUNTIME_URL")
    if not target:
        pytest.skip("Set TEST_RAKSHA_PG_RUNTIME_URL for disposable PostgreSQL integration")
    parsed = make_url(target)
    assert parsed.host == "localhost" and parsed.database == "raksha_test"
    assert parsed.username == "raksha_runtime" and parsed.query.get("hostaddr") == "127.0.0.1"
    settings = Settings(
        _env_file=None,
        environment="test",
        runtime_database_url=target,
        database_ssl_root_cert=os.environ["TEST_RAKSHA_PG_CA"],
    )
    app = create_app(settings)
    async with (
        app.router.lifespan_context(app),
        AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client,
    ):
        app.state.auth_provider = TestIdentityProvider()
        yield client, app.state.database_engine


@pytest.mark.anyio
async def test_concurrent_retry_and_cross_user_isolation(api):
    client, engine = api
    payload = incident()
    path = f"{PATH}/{payload['id']}"
    responses = await asyncio.gather(
        client.post(PATH, json=payload, headers=AUTH),
        client.post(PATH, json=payload, headers=AUTH),
    )
    assert sorted(response.status_code for response in responses) == [200, 201]
    assert responses[0].json() == responses[1].json()
    assert (
        await client.post(PATH, json={**payload, "risk_level": "low"}, headers=AUTH)
    ).status_code == 409
    assert (await client.get(path, headers=OTHER)).status_code == 404
    assert (await client.patch(path, json={"status": "resolved"}, headers=OTHER)).status_code == 404
    assert (await client.delete(path, headers=OTHER)).status_code == 404
    assert (await client.post(PATH, json=payload, headers=OTHER)).status_code == 201
    assert (await client.patch(path, json={"status": "resolved"}, headers=AUTH)).json()[
        "status"
    ] == "resolved"
    assert (await client.get(path, headers=OTHER)).json()["status"] == "open"
    assert (await client.delete(path, headers=AUTH)).status_code == 204
    assert (await client.delete(path, headers=AUTH)).status_code == 204
    assert (await client.get(path, headers=AUTH)).status_code == 404
    assert (await client.post(PATH, json=payload, headers=AUTH)).status_code == 410
    with engine.begin() as connection:
        assert (
            connection.exec_driver_sql("SELECT count(*) FROM raksha_backend.incidents").scalar_one()
            == 0
        )
    with pytest.raises(ProgrammingError) as denied, engine.begin() as connection:
        connection.exec_driver_sql(
            "SELECT pg_catalog.set_config('raksha.user_id', %s, true)", (str(FIRST),)
        )
        connection.exec_driver_sql(
            "INSERT INTO raksha_backend.incidents "
            "(owner_id,id,kind,occurred_at,risk_level,status,payload_hash) "
            "VALUES (%s,%s,'incident',now(),'high','open','test')",
            (SECOND, uuid4()),
        )
    assert denied.value.orig.sqlstate == "42501"


@pytest.mark.anyio
async def test_pagination_privacy_validation_and_database_constraint(api):
    client, engine = api
    bad = await client.post(
        PATH, json=incident(latitude=10, detection_summary="private"), headers=AUTH
    )
    assert bad.status_code == 422
    assert bad.json() == {"detail": "Invalid request"}
    assert (await client.get(PATH + "?limit=101", headers=AUTH)).status_code == 422
    assert (await client.get(PATH + f"?cursor={uuid4()}", headers=AUTH)).status_code == 400
    before = (await client.get(PATH + "/report", headers=AUTH)).json()["total"]
    created_ids = set()
    for _ in range(3):
        result = await client.post(
            PATH, json=incident(latitude=19.014, longitude=73.016), headers=AUTH
        )
        assert result.status_code == 201
        created_ids.add(result.json()["id"])
    first = (await client.get(PATH + "?limit=2", headers=AUTH)).json()
    second = (
        await client.get(PATH + f"?limit=2&cursor={first['next_cursor']}", headers=AUTH)
    ).json()
    assert {x["id"] for x in first["items"] + second["items"]} == created_ids
    assert second["next_cursor"] is None
    report = (await client.get(PATH + "/report", headers=AUTH)).json()
    assert report["total"] == before + 3
    heat = (await client.get(PATH + "/heat-map", headers=AUTH)).json()
    assert any(
        cell["latitude_floor"] == 19.0 and cell["longitude_floor"] == 73.0 for cell in heat["cells"]
    )
    assert (await client.get(PATH + "/heat-map", headers=OTHER)).json()["cells"] == []
    with pytest.raises(IntegrityError), engine.begin() as db:
        db.exec_driver_sql(
            "SELECT pg_catalog.set_config('raksha.user_id', %s, true)", (str(FIRST),)
        )
        db.exec_driver_sql(
            "INSERT INTO raksha_backend.incidents "
            "(owner_id,id,kind,occurred_at,risk_level,latitude,status,payload_hash) "
            "VALUES (%s,%s,'incident',now(),'high',100,'open','bad')",
            (FIRST, uuid4()),
        )


@pytest.mark.anyio
async def test_sos_alert_truthfulness_and_evidence(api):
    client, _ = api
    sos = incident(kind="sos")
    parent = PATH + "/" + sos["id"]
    assert (await client.post(PATH, json=sos, headers=AUTH)).status_code == 201
    alert = {"id": str(uuid4()), "channel": "sms"}
    assert (await client.post(parent + "/alerts", json=alert, headers=OTHER)).status_code == 404
    result = await client.post(parent + "/alerts", json=alert, headers=AUTH)
    assert result.status_code == 201
    assert result.json()["delivery_status"] == "not_sent"
    assert (await client.post(parent + "/alerts", json=alert, headers=AUTH)).status_code == 200
    assert (await client.get(parent + "/alerts", headers=AUTH)).json()["items"] == [result.json()]
    evidence = {
        "id": str(uuid4()),
        "media_type": "image/jpeg",
        "size_bytes": 32,
        "sha256": "a" * 64,
        "captured_at": sos["occurred_at"],
    }
    result = await client.post(parent + "/evidence", json=evidence, headers=AUTH)
    assert result.status_code == 201
    assert (await client.post(parent + "/evidence", json=evidence, headers=AUTH)).status_code == 200
    assert (await client.get(parent + "/evidence", headers=AUTH)).json()["items"] == [result.json()]
    assert (await client.get(parent + "/evidence", headers=OTHER)).status_code == 404
    delete = await client.delete(parent + "/evidence/" + evidence["id"], headers=AUTH)
    assert delete.status_code == 204
    assert (await client.get(parent + "/evidence", headers=AUTH)).json()["items"] == []
    assert (await client.post(parent + "/evidence", json=evidence, headers=AUTH)).status_code == 410


def test_legacy_evidence_payload_hash_is_stable():
    evidence = EvidenceInput(
        id=uuid4(),
        captured_at=datetime.now(UTC),
        media_type="image/jpeg",
        size_bytes=12,
        sha256="f" * 64,
    )
    parent = uuid4()
    old_payload = evidence.model_dump_json(
        exclude={"recording_origin", "duration_ms", "activation_reason"}
    )
    assert (
        payload_hash(evidence, parent)
        == hashlib.sha256(f"{parent}:{old_payload}".encode()).hexdigest()
    )
    extended = evidence.model_copy(update={"recording_origin": "automatic", "duration_ms": 250})
    assert payload_hash(extended, parent) != payload_hash(evidence, parent)


@pytest.mark.anyio
async def test_recording_metadata_sync(api):
    client, _ = api
    sos = incident(kind="sos")
    assert (await client.post(PATH, json=sos, headers=AUTH)).status_code == 201
    endpoint = f"{PATH}/{sos['id']}/evidence"
    metadata = {
        "id": str(uuid4()),
        "media_type": "audio/mp4",
        "size_bytes": 512,
        "sha256": "a" * 64,
        "captured_at": sos["occurred_at"],
        "recording_origin": "automatic",
        "duration_ms": 1000,
        "activation_reason": "Device-detected anomaly",
    }
    first = await client.post(endpoint, headers=AUTH, json=metadata)
    assert first.status_code == 201
    assert first.json()["recording_origin"] == "automatic"
    assert first.json()["duration_ms"] == 1000
    assert (await client.post(endpoint, headers=AUTH, json=metadata)).status_code == 200
    assert (await client.get(endpoint, headers=OTHER)).status_code == 404
