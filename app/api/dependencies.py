from logging import getLogger
from typing import Annotated

from fastapi import Depends, HTTPException, Request
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

from app.services.auth import AuthProvider, AuthUnavailable, InvalidToken, VerifiedUser

bearer = HTTPBearer(auto_error=False)
logger = getLogger("rakshachetna.auth")


def get_auth_provider(request: Request) -> AuthProvider | None:
    return getattr(request.app.state, "auth_provider", None)


def require_user(
    credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(bearer)],
    provider: Annotated[AuthProvider | None, Depends(get_auth_provider)],
) -> VerifiedUser:
    try:
        if (
            credentials is None
            or not credentials.credentials
            or any(char.isspace() for char in credentials.credentials)
        ):
            raise InvalidToken("missing_or_malformed_bearer")
        if provider is None:
            raise AuthUnavailable
        return provider.verify(credentials.credentials)
    except InvalidToken as exc:
        logger.debug("Authentication rejected: %s", exc.reason)
        raise HTTPException(
            401, "Invalid or missing credentials", {"WWW-Authenticate": "Bearer"}
        ) from None
    except AuthUnavailable:
        logger.debug("Authentication unavailable: provider_unavailable")
        raise HTTPException(503, "Authentication temporarily unavailable") from None


CurrentUser = Annotated[VerifiedUser, Depends(require_user)]
