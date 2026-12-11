from typing import Annotated, Literal
from uuid import UUID

from fastapi import APIRouter, HTTPException
from pydantic import StringConstraints
from sqlalchemy import text

from app.api.incident_dependencies import OwnerSession
from app.schemas.incident import StrictInput

router = APIRouter(prefix="/devices", tags=["Devices"])


class TokenRegistration(StrictInput):
    binding_id: UUID
    platform: Literal["android"]
    token: Annotated[str, StringConstraints(min_length=1, max_length=1024, pattern=r"^[!-~]+$")]


@router.put("/{installation_id}/push-token", status_code=204)
def register(installation_id: UUID, body: TokenRegistration, db: OwnerSession) -> None:
    success = db.scalar(
        text("SELECT raksha_backend.push_register(:installation_id, :token, :binding_id)"),
        {"installation_id": installation_id, "token": body.token, "binding_id": body.binding_id},
    )
    if success is None:
        raise HTTPException(403, "Approved responder role required")
    if not success:
        raise HTTPException(409, "Device registration unavailable")


@router.delete("/{installation_id}/push-token", status_code=204)
def unregister(installation_id: UUID, db: OwnerSession) -> None:
    db.execute(
        text("SELECT raksha_backend.push_unregister(:installation_id)"),
        {"installation_id": installation_id},
    )
