from unittest.mock import MagicMock

import pytest
from httpx import ASGITransport, AsyncClient
from sqlalchemy.exc import OperationalError

from app.core.config import Settings
from app.main import create_app

pytestmark = pytest.mark.anyio


@pytest.fixture
def anyio_backend():
    return "asyncio"


@pytest.fixture
async def client():
    app = create_app(Settings(_env_file=None))
    async with (
        app.router.lifespan_context(app),
        AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as test_client,
    ):
        yield test_client


async def test_liveness_and_database_readiness_without_credentials(client):
    response = await client.get("/")
    assert response.status_code == 200
    assert response.json() == {"message": "RakshaChetna Backend is running!"}

    response = await client.get("/api/v1/health")
    assert response.status_code == 200
    assert response.json() == {"status": "ok"}

    response = await client.get("/api/v1/health/db")
    assert response.status_code == 503
    assert response.json() == {"status": "unavailable"}


async def test_openapi_documents_health_identity_and_incident_routes(client):
    response = await client.get("/openapi.json")
    assert response.status_code == 200
    assert set(response.json()["paths"]) >= {
        "/api/v1/health",
        "/api/v1/health/db",
        "/api/v1/auth/me",
        "/api/v1/auth/verification",
        "/api/v1/profile",
        "/api/v1/roles/me",
        "/api/v1/assistance/requests",
        "/api/v1/community/heat-map",
        "/api/v1/incidents",
        "/api/v1/incidents/report",
        "/api/v1/incidents/heat-map",
        "/api/v1/incidents/{incident_id}",
        "/api/v1/incidents/{incident_id}/alerts",
        "/api/v1/incidents/{incident_id}/evidence",
        "/api/v1/incidents/{incident_id}/evidence/{evidence_id}",
    }
    assert "503" in response.json()["paths"]["/api/v1/health/db"]["get"]["responses"]
    assert (await client.get("/docs")).status_code == 200


@pytest.mark.parametrize(
    ("method", "path"),
    [("GET", "/incidents"), ("POST", "/incidents"), ("POST", "/risk"), ("POST", "/sensor-data")],
)
@pytest.mark.parametrize("suffix", ["", "/"])
async def test_legacy_endpoints_are_unreachable(client, method, path, suffix):
    response = await client.request(method, path + suffix, follow_redirects=False)
    assert response.status_code == 404


async def test_database_readiness_sanitizes_connection_error(monkeypatch):
    engine = MagicMock()
    engine.begin.side_effect = OperationalError(None, None, RuntimeError("sensitive detail"))
    monkeypatch.setattr("app.main.create_database_engine", lambda settings: engine)

    app = create_app(Settings(_env_file=None))
    async with (
        app.router.lifespan_context(app),
        AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client,
    ):
        engine.begin.assert_not_called()
        assert (await client.get("/api/v1/health")).status_code == 200
        response = await client.get("/api/v1/health/db")
        assert response.status_code == 503
        assert response.json() == {"status": "unavailable"}
        engine.begin.assert_called_once()
    engine.dispose.assert_called_once()


async def test_database_readiness_with_successful_probe(monkeypatch):
    engine = MagicMock()
    connection = engine.begin.return_value.__enter__.return_value
    connection.execute.return_value.scalar_one.return_value = 1
    monkeypatch.setattr("app.main.create_database_engine", lambda settings: engine)
    app = create_app(Settings(_env_file=None))
    async with (
        app.router.lifespan_context(app),
        AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client,
    ):
        response = await client.get("/api/v1/health/db")
        assert response.status_code == 200
        assert response.json() == {"status": "ok"}
    connection.exec_driver_sql.assert_called_once_with("SET TRANSACTION READ ONLY")
    assert str(connection.execute.call_args.args[0]) == "SELECT 1"
