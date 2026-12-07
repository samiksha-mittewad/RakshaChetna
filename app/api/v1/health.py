from fastapi import APIRouter, Request, Response, status

from app.schemas.health import DatabaseHealth, Health
from app.services.health import database_is_ready

router = APIRouter(prefix="/health", tags=["Health"])


@router.get("", response_model=Health)
def liveness() -> Health:
    return Health(status="ok")


@router.get(
    "/db",
    response_model=DatabaseHealth,
    responses={503: {"model": DatabaseHealth, "description": "Database unavailable"}},
)
def database_readiness(request: Request, response: Response) -> DatabaseHealth:
    engine = getattr(request.app.state, "database_engine", None)
    if not database_is_ready(engine):
        response.status_code = status.HTTP_503_SERVICE_UNAVAILABLE
        return DatabaseHealth(status="unavailable")
    return DatabaseHealth(status="ok")
