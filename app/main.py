from contextlib import asynccontextmanager
from logging import getLogger

import anyio
import firebase_admin
import httpx
from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse

from app.api.incident_dependencies import UserRateLimit
from app.api.privacy import IncidentPrivacyMiddleware
from app.api.v1.assistance import router as assistance_router
from app.api.v1.auth import router as auth_router
from app.api.v1.community import router as community_router
from app.api.v1.devices import router as device_router
from app.api.v1.health import router as health_router
from app.api.v1.incidents import router as incident_router
from app.api.v1.profiles import router as profile_router
from app.api.v1.roles import router as roles_router
from app.core.config import Settings
from app.database import create_database_engine
from app.services.push import initialize, run_worker
from app.services.supabase_auth import SupabaseAuth


def create_app(settings: Settings | None = None) -> FastAPI:
    settings = settings if settings is not None else Settings()

    @asynccontextmanager
    async def lifespan(application: FastAPI):
        if settings.environment == "production":
            if settings.database_url is not None or settings.migration_database_url is not None:
                raise RuntimeError("Production accepts only the restricted runtime database URL")
            if not (
                settings.runtime_database_url
                and settings.database_ssl_root_cert
                and settings.supabase_url
                and settings.jwt_issuer
                and settings.jwt_audience
            ):
                raise RuntimeError("Production requires runtime database, CA, and Auth settings")
        logger = getLogger("rakshachetna")
        logger.setLevel(settings.log_level)
        engine = create_database_engine(settings)
        application.state.database_engine = engine
        try:
            with httpx.Client(timeout=4, trust_env=False, follow_redirects=False) as client:
                application.state.auth_provider = None
                if settings.supabase_url and settings.jwt_issuer and settings.jwt_audience:
                    key = settings.supabase_publishable_key
                    application.state.auth_provider = SupabaseAuth(
                        str(settings.supabase_url),
                        str(settings.jwt_issuer),
                        settings.jwt_audience,
                        client,
                        key.get_secret_value() if key else None,
                    )
                logger.info("RakshaChetna API starting")
                firebase = initialize(settings.firebase_service_account_json) if engine else None
                if firebase is None:
                    yield
                else:
                    try:
                        async with anyio.create_task_group() as tasks:
                            tasks.start_soon(run_worker, engine, firebase)
                            try:
                                yield
                            finally:
                                tasks.cancel_scope.cancel()
                    finally:
                        firebase_admin.delete_app(firebase)
        finally:
            application.state.auth_provider = None
            if engine is not None:
                engine.dispose()
            application.state.database_engine = None

    application = FastAPI(title="RakshaChetna Backend", version="1.0.0", lifespan=lifespan)
    application.state.incident_rate_limit = UserRateLimit()
    application.state.admin_user_ids = settings.admin_user_ids
    application.state.community_bounds = settings.community_bounds
    application.state.community_coverage_name = settings.community_coverage_name
    application.add_middleware(IncidentPrivacyMiddleware)

    @application.exception_handler(RequestValidationError)
    async def invalid_input(_request: Request, _exception: RequestValidationError):
        return JSONResponse(status_code=422, content={"detail": "Invalid request"})

    if settings.cors_origins:
        application.add_middleware(
            CORSMiddleware,
            allow_origins=settings.cors_origins,
            allow_methods=["GET", "POST", "PUT", "PATCH", "DELETE"],
            allow_headers=["Authorization", "Content-Type"],
        )

    @application.get("/", include_in_schema=False)
    def home() -> dict[str, str]:
        return {"message": "RakshaChetna Backend is running!"}

    application.include_router(health_router, prefix="/api/v1")
    application.include_router(auth_router, prefix="/api/v1")
    application.include_router(incident_router, prefix="/api/v1")
    application.include_router(profile_router, prefix="/api/v1")
    application.include_router(roles_router, prefix="/api/v1")
    application.include_router(assistance_router, prefix="/api/v1")
    application.include_router(device_router, prefix="/api/v1")
    application.include_router(community_router, prefix="/api/v1")
    return application


app = create_app()
