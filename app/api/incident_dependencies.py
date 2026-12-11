from collections import OrderedDict
from collections.abc import Iterator
from threading import Lock
from time import monotonic
from typing import Annotated
from uuid import UUID

from fastapi import Depends, HTTPException, Request
from sqlalchemy import text
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.orm import Session

from app.api.dependencies import CurrentUser
from app.database import create_session_factory


class UserRateLimit:
    """Bounded, per-process authenticated route quota."""

    def __init__(self, limit: int = 120, window: int = 60, capacity: int = 4096):
        self.limit = limit
        self.window = window
        self.capacity = capacity
        self._entries: OrderedDict[UUID, tuple[float, int]] = OrderedDict()
        self._lock = Lock()

    def allow(self, user_id: UUID) -> bool:
        with self._lock:
            now = monotonic()
            while self._entries and next(iter(self._entries.values()))[0] <= now:
                self._entries.popitem(last=False)
            current = self._entries.get(user_id)
            if current is None:
                if len(self._entries) >= self.capacity:
                    return False
                self._entries[user_id] = (now + self.window, 1)
                return True
            expiry, count = current
            if count >= self.limit:
                return False
            self._entries[user_id] = (expiry, count + 1)
            return True


def owner_session(request: Request, user: CurrentUser) -> Iterator[Session]:
    limiter = request.app.state.incident_rate_limit
    if not limiter.allow(user.user_id):
        raise HTTPException(429, "Rate limit exceeded", {"Retry-After": str(limiter.window)})
    engine = getattr(request.app.state, "database_engine", None)
    if engine is None:
        raise HTTPException(503, "Incident storage unavailable")
    try:
        with create_session_factory(engine).begin() as session:
            session.execute(text("SET LOCAL statement_timeout = '5s'"))
            session.execute(
                text(
                    "SELECT pg_catalog.set_config('raksha.user_id', :owner, true),"
                    " pg_catalog.set_config('raksha.is_admin', :admin, true)"
                ),
                {
                    "owner": str(user.user_id),
                    "admin": "on" if user.user_id in request.app.state.admin_user_ids else "off",
                },
            )
            yield session
    except SQLAlchemyError:
        raise HTTPException(503, "Incident storage unavailable") from None


OwnerSession = Annotated[Session, Depends(owner_session, scope="function")]
