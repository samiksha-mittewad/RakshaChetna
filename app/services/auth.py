from dataclasses import dataclass
from typing import Protocol
from uuid import UUID


@dataclass(frozen=True)
class VerifiedUser:
    user_id: UUID


class InvalidToken(Exception):
    def __init__(self, reason: str = "invalid_token"):
        super().__init__()
        self.reason = reason


class AuthUnavailable(Exception):
    pass


class AuthProvider(Protocol):
    def verify(self, token: str) -> VerifiedUser: ...
