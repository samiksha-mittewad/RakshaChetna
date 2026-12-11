"""Dispatch private assistance notifications from the durable PostgreSQL outbox."""

import json
from datetime import UTC, datetime, timedelta
from logging import getLogger

import anyio
import firebase_admin
from firebase_admin import credentials, exceptions, messaging
from sqlalchemy import text
from sqlalchemy.exc import SQLAlchemyError

from app.database import create_session_factory

LOGGER = getLogger("rakshachetna.push")


def initialize(secret):
    if secret is None or not secret.get_secret_value().strip():
        return None
    try:
        return firebase_admin.initialize_app(
            credentials.Certificate(json.loads(secret.get_secret_value())),
            {"httpTimeout": 5},
            name=f"raksha-{id(secret)}",
        )
    except ValueError, TypeError, KeyError:
        LOGGER.warning("Firebase configuration unavailable; assistance inbox remains active")
        return None


def send(app, job):
    ttl = min(60, int((job["expires_at"] - datetime.now(UTC)).total_seconds()))
    if ttl <= 0:
        return "failed"
    request_id = str(job["request_id"])
    message = messaging.Message(
        token=job["token"],
        data={
            "type": "assistance_request",
            "request_id": request_id,
            "binding_id": str(job["binding_id"]),
        },
        android=messaging.AndroidConfig(ttl=timedelta(seconds=ttl), priority="high"),
    )
    try:
        messaging.send(message, app=app)
    except messaging.UnregisteredError, messaging.SenderIdMismatchError:
        return "invalid"
    except (
        exceptions.UnavailableError,
        exceptions.InternalError,
        exceptions.DeadlineExceededError,
        messaging.QuotaExceededError,
    ):
        return "retry"
    except exceptions.FirebaseError:
        LOGGER.warning("Firebase rejected an assistance send")
        return "failed"
    except Exception:
        LOGGER.warning("Firebase assistance send unavailable")
        return "retry"
    return "accepted"


def dispatch_one(factory, app):
    with factory.begin() as session:
        session.execute(text("SET LOCAL statement_timeout = '5s'"))
        job = session.execute(text("SELECT * FROM raksha_backend.push_claim()")).mappings().first()
    if job is None:
        return False
    result = send(app, job)
    with factory.begin() as session:
        session.execute(text("SET LOCAL statement_timeout = '5s'"))
        session.execute(
            text(
                "SELECT raksha_backend.push_finish(:request_id, :installation_id, "
                ":generation, :attempts, :result)"
            ),
            {key: job[key] for key in ("request_id", "installation_id", "generation", "attempts")}
            | {"result": result},
        )
    return True


def prune(factory):
    with factory.begin() as session:
        session.execute(text("SET LOCAL statement_timeout = '5s'"))
        session.execute(text("SELECT raksha_backend.push_prune()"))


async def run_worker(engine, app):
    factory = create_session_factory(engine)
    next_prune = 0.0
    while True:
        try:
            if anyio.current_time() >= next_prune:
                await anyio.to_thread.run_sync(prune, factory)
                next_prune = anyio.current_time() + 3600
            dispatched = await anyio.to_thread.run_sync(dispatch_one, factory, app)
        except SQLAlchemyError:
            LOGGER.warning("Assistance push queue unavailable")
            await anyio.sleep(30)
        else:
            await anyio.sleep(0.2 if dispatched else 5)
