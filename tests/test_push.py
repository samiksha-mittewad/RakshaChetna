from datetime import UTC, datetime, timedelta
from uuid import uuid4

from firebase_admin import messaging

from app.services.push import send


def test_push_payload_is_data_only_and_stable(monkeypatch):
    messages = []
    monkeypatch.setattr(messaging, "send", lambda message, **kwargs: messages.append(message))
    job = {
        "request_id": uuid4(),
        "binding_id": uuid4(),
        "token": "test-token",
        "expires_at": datetime.now(UTC) + timedelta(seconds=300),
    }
    assert send(None, job) == send(None, job) == "accepted"
    assert messages[0].data["type"] == "assistance_request"
    assert messages[0].data["binding_id"] == str(job["binding_id"])
    assert messages[0].notification is None
    assert messages[0].data == messages[1].data
    assert set(messages[0].data) == {"binding_id", "request_id", "type"}
    assert messages[0].data["request_id"] == str(job["request_id"])
    assert messages[0].android.ttl == timedelta(seconds=60)
    job["expires_at"] = datetime.now(UTC) - timedelta(seconds=1)
    assert send(None, job) == "failed"
    assert len(messages) == 2


def test_invalid_token_and_retry_errors_are_distinct(monkeypatch):
    job = {
        "request_id": uuid4(),
        "binding_id": uuid4(),
        "token": "test-token",
        "expires_at": datetime.now(UTC) + timedelta(seconds=300),
    }

    def fail(error):
        def fake_send(*args, **kwargs):
            raise error

        monkeypatch.setattr(messaging, "send", fake_send)

    fail(messaging.UnregisteredError("gone"))
    assert send(None, job) == "invalid"
    fail(messaging.QuotaExceededError("quota"))
    assert send(None, job) == "retry"
