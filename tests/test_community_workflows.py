import asyncio
import os
from datetime import UTC, datetime, timedelta
from uuid import uuid4

import pytest
from httpx import ASGITransport, AsyncClient
from pydantic import SecretStr
from sqlalchemy.engine import make_url

from app.core.config import Settings
from app.database import create_postgres_engine
from app.main import create_app
from app.services.auth import InvalidToken, VerifiedUser

PREFIX = "/api/v1"


class IdentityProvider:
    def __init__(self, users):
        self.users = users

    def verify(self, token):
        if token not in self.users:
            raise InvalidToken
        return VerifiedUser(self.users[token])

    def get_account(self, token, user_id):
        assert self.users[token] == user_id
        return {"email": "fixture@example.invalid", "email_confirmed_at": "confirmed"}

    def get_legacy_profile(self, token, user_id):
        assert self.users[token] == user_id
        return {"full_name": "Existing fixture"}


@pytest.fixture
def anyio_backend():
    return "asyncio"


@pytest.fixture
async def collective():
    target = os.getenv("TEST_RAKSHA_PG_RUNTIME_URL")
    if not target:
        pytest.skip("Requires disposable PostgreSQL")
    parsed = make_url(target)
    assert parsed.host == "localhost" and parsed.database == "raksha_test"
    assert parsed.username == "raksha_runtime" and parsed.query.get("hostaddr") == "127.0.0.1"
    people = {name: uuid4() for name in ("owner", "first", "second", "admin", "outsider")}
    people.update({f"reporter{i}": uuid4() for i in range(5)})
    settings = Settings(
        _env_file=None,
        environment="test",
        runtime_database_url=target,
        database_ssl_root_cert=os.environ["TEST_RAKSHA_PG_CA"],
        admin_user_ids={people["admin"]},
    )
    app = create_app(settings)
    async with (
        app.router.lifespan_context(app),
        AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client,
    ):
        app.state.auth_provider = IdentityProvider(people)

        async def call(method, path, who="owner", body=None):
            return await client.request(
                method, PREFIX + path, headers={"Authorization": f"Bearer {who}"}, json=body
            )

        yield call, people, app.state.database_engine


@pytest.fixture
def disposable_owner(collective):
    target = os.getenv("TEST_RAKSHA_PG_MIGRATION_URL")
    if not target:
        pytest.skip("Requires disposable migration login for time-based fixtures")
    url = make_url(target)
    assert url.host == "localhost" and url.database == "raksha_test"
    assert url.username == "raksha_migrator" and url.query.get("hostaddr") == "127.0.0.1"
    migration_url = url.set(drivername="postgresql+psycopg").render_as_string(hide_password=False)
    engine = create_postgres_engine(SecretStr(migration_url), os.environ["TEST_RAKSHA_PG_CA"])
    try:
        yield engine
    finally:
        engine.dispose()


async def approve(call, people, who):
    data = {"role": "VOLUNTEER", "display_name": who, "locality": "Bibvewadi"}
    response = await call("POST", "/roles/applications", who, data)
    assert response.status_code == 201, response.text
    response = await call(
        "PATCH",
        f"/admin/role-applications/{people[who]}/VOLUNTEER",
        "admin",
        {"status": "approved"},
    )
    assert response.status_code == 200, response.text
    response = await call("PATCH", "/roles/VOLUNTEER/availability", who, {"available": True})
    assert response.status_code == 200, response.text


@pytest.mark.anyio
async def test_profile_and_role_isolation(collective):
    call, people, _ = collective
    assert (await call("GET", "/roles/me")).json()["roles"] == ["USER"]
    profile = await call("GET", "/profile")
    assert profile.status_code == 200, profile.text
    assert profile.json()["full_name"] == "Existing fixture"
    assert profile.json()["account"]["email_verified"]
    result = await call(
        "PATCH", "/profile", body={"address": "private fixture", "monitoring_enabled": True}
    )
    assert result.status_code == 200, result.text
    assert result.json()["full_name"] == "Existing fixture"
    assert (await call("GET", "/profile", "outsider")).json()["address"] is None
    assert (await call("PATCH", "/profile", body={"email_verified": True})).status_code == 422
    assert (await call("GET", "/admin/role-applications")).status_code == 403
    assert (
        await call(
            "POST",
            "/roles/applications",
            body={"role": "ADMIN", "display_name": "fixture", "locality": "Bibvewadi"},
        )
    ).status_code == 422
    assert (
        await call(
            "POST",
            "/roles/applications",
            "admin",
            {
                "role": "VOLUNTEER",
                "display_name": "fixture",
                "locality": "Bibvewadi",
            },
        )
    ).status_code == 201
    assert (
        await call(
            "PATCH",
            f"/admin/role-applications/{people['admin']}/VOLUNTEER",
            "admin",
            {"status": "approved"},
        )
    ).status_code == 403
    await approve(call, people, "first")
    assert "VOLUNTEER" in (await call("GET", "/roles/me", "first")).json()["roles"]
    application = {
        "role": "ORGANIZATION",
        "display_name": "Fixture organization",
        "organization": "Fixture organization",
        "locality": "Bibvewadi",
    }
    assert (await call("POST", "/roles/applications", "first", application)).status_code == 201
    response = await call(
        "PATCH",
        f"/admin/role-applications/{people['first']}/ORGANIZATION",
        "admin",
        {"status": "approved"},
    )
    assert response.status_code == 200
    assert set((await call("GET", "/roles/me", "first")).json()["roles"]) == {
        "USER",
        "VOLUNTEER",
        "ORGANIZATION",
    }


@pytest.mark.anyio
async def test_assistance_matching_concurrency_and_expiration(collective):
    call, people, _ = collective
    for name in ("first", "second"):
        await approve(call, people, name)
    rid = str(uuid4())
    data = {
        "id": rid,
        "locality": "Bibvewadi",
        "location_consent": True,
        "latitude": 18.47,
        "longitude": 73.87,
    }
    base = "/assistance/requests"
    item = base + "/" + rid
    create = await call("POST", base, body=data)
    assert create.status_code == 201, create.text
    assert create.json()["delivery_status"] == "inbox_only"
    assert (await call("POST", base, body=data)).status_code == 200
    assert (await call("GET", "/assistance/inbox", "outsider")).status_code == 403
    inbox = (await call("GET", "/assistance/inbox", "first")).json()
    assert [row["id"] for row in inbox] == [rid]
    assert "latitude" not in inbox[0] and inbox[0]["incident_id"] is None
    assert (await call("GET", item + "/location", "first")).status_code == 404
    action = {"action": "accept", "role": "VOLUNTEER"}
    attempts = await asyncio.gather(
        *(call("POST", item + "/actions", name, action) for name in ("first", "second"))
    )
    codes = [r.status_code for r in attempts]
    assert codes.count(200) == 1 and all(code in {200, 404, 409} for code in codes), codes
    winner = ("first", "second")[codes.index(200)]
    loser = "second" if winner == "first" else "first"
    location = await call("GET", item + "/location", winner)
    assert location.status_code == 200, location.text
    assert (await call("GET", item + "/location", loser)).status_code == 404
    assert (
        await call(
            "PATCH",
            f"/admin/role-applications/{people[winner]}/VOLUNTEER",
            "admin",
            {"status": "suspended"},
        )
    ).status_code == 200
    assert (await call("GET", item + "/location", winner)).status_code == 404
    assert (await call("GET", "/assistance/inbox", winner)).status_code == 403
    assert (await call("POST", item + "/actions", body={"action": "cancel"})).status_code == 200
    assert (await call("GET", item)).json()["status"] == "cancelled"


@pytest.mark.anyio
async def test_community_limits_and_moderation(collective, disposable_owner):
    call, people, _ = collective
    area = "/community/area-risk?latitude=18.471&longitude=73.871"
    assert (await call("GET", area)).json()["observed_risk"] == "insufficient_data"
    recent = (datetime.now(UTC) - timedelta(days=2)).isoformat()
    assert (
        await call("PATCH", "/profile", body={"allow_community_contribution": False})
    ).status_code == 200
    assert (
        await call(
            "POST",
            "/community/reports",
            body={
                "id": str(uuid4()),
                "latitude": 18.471,
                "longitude": 73.871,
                "severity": 3,
                "occurred_at": recent,
            },
        )
    ).status_code == 403
    report_ids = []
    for i in range(5):
        who = f"reporter{i}"
        rid = str(uuid4())
        report_ids.append(rid)
        data = {
            "id": rid,
            "latitude": 18.471,
            "longitude": 73.871,
            "severity": 3,
            "occurred_at": recent,
        }
        response = await call("POST", "/community/reports", who, data)
        assert response.status_code == 201, response.text
        assert "latitude" not in response.json()
        assert response.json()["state"] == "pending"
        assert (await call("POST", "/community/reports", who, data)).status_code == 200
        response = await call(
            "PATCH", f"/admin/community/reports/{rid}", "admin", {"state": "approved"}
        )
        assert response.status_code == 200, response.text
        assert people[who] != people["admin"]
    assert (await call("GET", "/community/reports", "outsider")).json() == []
    # Reviews wait for the UTC day boundary before appearing in the aggregated view.
    assert (await call("GET", area)).json()["observed_risk"] == "insufficient_data"
    assert (await call("GET", "/community/heat-map")).json()["cells"] == []
    assert (await call("GET", "/community/area-risk?latitude=0&longitude=0")).status_code == 422
    with disposable_owner.begin() as connection:
        for rid in report_ids[:4]:
            connection.exec_driver_sql(
                "UPDATE raksha_backend.community_reports SET reviewed_at=now()-interval '1 day' "
                "WHERE id=%s",
                (rid,),
            )
    assert (await call("GET", area)).json()["observed_risk"] == "insufficient_data"
    with disposable_owner.begin() as connection:
        connection.exec_driver_sql(
            "UPDATE raksha_backend.community_reports SET reviewed_at=now()-interval '1 day' "
            "WHERE id=%s",
            (report_ids[4],),
        )
    cell = (await call("GET", area)).json()
    assert cell["observation_count_band"] == "threshold_met"
    assert cell["contextual_only"] is True
    assert {
        key: cell[key]
        for key in (
            "latitude_floor",
            "longitude_floor",
            "observed_risk",
            "confidence",
            "freshness",
            "sources",
        )
    } == {
        "latitude_floor": 18.47,
        "longitude_floor": 73.87,
        "observed_risk": "high",
        "confidence": "limited",
        "freshness": "recent",
        "sources": ["community"],
    }
    assert (await call("GET", "/community/heat-map")).json()["cells"] == [cell]


@pytest.mark.anyio
async def test_declined_and_expired_requests(collective, disposable_owner):
    call, people, _ = collective
    await approve(call, people, "first")
    rid = str(uuid4())
    base = "/assistance/requests"
    item = base + "/" + rid
    assert (await call("POST", base, body={"id": rid, "locality": "Bibvewadi"})).status_code == 201
    assert (
        await call("POST", item + "/actions", "first", {"action": "decline"})
    ).status_code == 200
    assert (await call("GET", "/assistance/inbox", "first")).json() == []
    assert (await call("POST", item + "/actions", "first", {"action": "accept"})).status_code == 409
    with disposable_owner.begin() as connection:
        connection.exec_driver_sql(
            "UPDATE raksha_backend.assistance_requests SET "
            "created_at=now()-interval '31 min', expires_at=now()-interval '1 min' WHERE id=%s",
            (rid,),
        )
    assert (await call("GET", item)).json()["status"] == "expired"
    assert (await call("GET", item, "first")).status_code == 404
    assert (await call("POST", item + "/actions", body={"action": "cancel"})).status_code == 409


@pytest.mark.anyio
async def test_private_incident_contribution_requires_consent_and_owner(collective):
    call, _, _ = collective
    incident_id = str(uuid4())
    now = datetime.now(UTC).isoformat()
    incident = await call(
        "POST", "/incidents", body={"id": incident_id, "kind": "sos", "occurred_at": now}
    )
    assert incident.status_code == 201
    body = {
        "id": str(uuid4()),
        "latitude": 18.481,
        "longitude": 73.881,
        "severity": 2,
        "occurred_at": now,
        "category": "harassment",
        "private_incident_id": incident_id,
    }
    assert (await call("POST", "/community/reports", body=body)).status_code == 422
    body["incident_share_consent"] = True
    assert (await call("POST", "/community/reports", "outsider", body)).status_code == 404
    result = await call("POST", "/community/reports", body=body)
    assert result.status_code == 201, result.text
    assert result.json()["category"] == "harassment"
    assert result.json()["state"] == "pending"
    assert incident_id not in result.text
    assert (await call("POST", "/community/reports", body=body)).status_code == 200
    assert (
        await call("POST", "/community/reports", body=body | {"id": str(uuid4())})
    ).status_code == 409
    rid = body["id"]
    assert (
        await call("PATCH", f"/admin/community/reports/{rid}", "outsider", {"state": "approved"})
    ).status_code == 403
    rejected = await call(
        "PATCH", f"/admin/community/reports/{rid}", "admin", {"state": "rejected"}
    )
    assert rejected.json()["state"] == "rejected"


@pytest.mark.anyio
async def test_push_registration_outbox_and_provider_state(collective):
    from sqlalchemy import text

    from app.database import create_session_factory

    call, people, engine = collective
    installation = str(uuid4())
    path = f"/devices/{installation}/push-token"
    token = f"device-{uuid4()}"
    registration = {"token": token, "platform": "android", "binding_id": str(uuid4())}
    assert (await call("PUT", path, "first", registration)).status_code == 403
    await approve(call, people, "first")
    await approve(call, people, "second")
    assert (await call("PUT", path, "first", registration)).status_code == 204
    assert (await call("PUT", path, "outsider", registration)).status_code == 403
    assert (await call("DELETE", path, "outsider")).status_code == 204
    request_id = str(uuid4())
    body = {"id": request_id, "locality": "Bibvewadi"}
    assert (await call("POST", "/assistance/requests", body=body)).status_code == 201
    assert (await call("POST", "/assistance/requests", body=body)).status_code == 200
    assert (await call("PUT", path, "first", registration)).status_code == 204
    factory = create_session_factory(engine)
    with factory.begin() as db:
        job = db.execute(text("SELECT * FROM raksha_backend.push_claim()")).mappings().one()
        assert str(job["request_id"]) == request_id
        assert job["token"] == token
        assert str(job["binding_id"]) == registration["binding_id"]
        assert db.execute(text("SELECT * FROM raksha_backend.push_claim()")).first() is None
        db.execute(
            text(
                "SELECT raksha_backend.push_finish(:request_id, :installation_id, "
                ":generation, :attempts, 'accepted')"
            ),
            {key: job[key] for key in ("request_id", "installation_id", "generation", "attempts")},
        )
    detail = await call("GET", f"/assistance/requests/{request_id}")
    assert detail.json()["push_status"] == "provider_accepted"
    assert detail.json()["delivery_status"] == "inbox_only"
    assert (await call("GET", f"/assistance/requests/{request_id}", "first")).json()[
        "push_status"
    ] is None
    assert (
        await call("PUT", path, "second", registration | {"binding_id": str(uuid4())})
    ).status_code == 204
    assert (await call("DELETE", path, "first")).status_code == 204
    body["id"] = str(uuid4())
    assert (await call("POST", "/assistance/requests", body=body)).status_code == 201
    with factory.begin() as db:
        job = db.execute(text("SELECT * FROM raksha_backend.push_claim()")).mappings().one()
        db.execute(
            text(
                "SELECT raksha_backend.push_finish(:request_id, :installation_id, "
                ":generation, :attempts, 'invalid')"
            ),
            {key: job[key] for key in ("request_id", "installation_id", "generation", "attempts")},
        )
    body["id"] = str(uuid4())
    assert (await call("POST", "/assistance/requests", body=body)).status_code == 201
    with factory.begin() as db:
        assert db.execute(text("SELECT * FROM raksha_backend.push_claim()")).first() is None
