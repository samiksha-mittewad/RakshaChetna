from datetime import UTC, datetime
from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, HTTPException, Query, Response
from sqlalchemy import select, update

from app.api.dependencies import CurrentUser
from app.api.incident_dependencies import OwnerSession
from app.models.incident import Alert, Evidence, Incident
from app.schemas.incident import (
    AlertInput,
    AlertView,
    EvidenceInput,
    EvidenceView,
    HeatMap,
    IncidentError,
    IncidentInput,
    IncidentReport,
    IncidentUpdate,
    IncidentView,
    Page,
)
from app.services import incidents as service

router = APIRouter(
    prefix="/incidents",
    tags=["Incidents"],
    responses={
        401: {"model": IncidentError, "description": "Invalid or missing credentials"},
        413: {"model": IncidentError, "description": "Request body too large"},
        422: {"model": IncidentError, "description": "Invalid request"},
        429: {"model": IncidentError, "description": "Authenticated rate limit exceeded"},
        503: {"model": IncidentError, "description": "Authentication or storage unavailable"},
    },
)
PageSize = Annotated[int, Query(ge=1, le=100)]
Window = Annotated[int, Query(ge=1, le=90)]


def page[T](rows, limit: int, schema: type[T]) -> Page[T]:
    return Page[schema](
        items=[schema.model_validate(item) for item in rows[:limit]],
        next_cursor=rows[limit - 1].id if len(rows) > limit else None,
    )


@router.post(
    "",
    response_model=IncidentView,
    status_code=201,
    responses={200: {"description": "Identical replay"}, 409: {"description": "Conflict"}},
)
def create_incident(body: IncidentInput, user: CurrentUser, db: OwnerSession, response: Response):
    item, created = service.insert_once(db, Incident, user.user_id, body)
    if not created:
        response.status_code = 200
    return IncidentView.model_validate(item)


@router.get("", response_model=Page[IncidentView])
def list_incidents(
    user: CurrentUser, db: OwnerSession, limit: PageSize = 25, cursor: UUID | None = None
):
    return page(service.list_incidents(db, user.user_id, limit, cursor), limit, IncidentView)


@router.get("/report", response_model=IncidentReport)
def report(user: CurrentUser, db: OwnerSession, days: Window = 30):
    return service.report(db, user.user_id, days)


@router.get("/heat-map", response_model=HeatMap)
def heat_map(user: CurrentUser, db: OwnerSession, days: Window = 30):
    return service.heat_map(db, user.user_id, days)


@router.get("/{incident_id}", response_model=IncidentView)
def get_incident(incident_id: UUID, user: CurrentUser, db: OwnerSession):
    return IncidentView.model_validate(service.incident_for_owner(db, user.user_id, incident_id))


@router.patch("/{incident_id}", response_model=IncidentView)
def update_incident(incident_id: UUID, body: IncidentUpdate, user: CurrentUser, db: OwnerSession):
    item = service.incident_for_owner(db, user.user_id, incident_id, lock=True)
    item.status = body.status
    return IncidentView.model_validate(item)


@router.delete("/{incident_id}", status_code=204)
def delete_incident(incident_id: UUID, user: CurrentUser, db: OwnerSession):
    item = db.scalars(
        select(Incident)
        .where(Incident.owner_id == user.user_id, Incident.id == incident_id)
        .with_for_update()
    ).one_or_none()
    if item is None:
        raise HTTPException(404, "Incident not found")
    if item.deleted_at is None:
        item.deleted_at = datetime.now(UTC)
        item.latitude = item.longitude = item.detection_summary = None
        db.execute(
            update(Evidence)
            .where(
                Evidence.owner_id == user.user_id,
                Evidence.incident_id == item.id,
                Evidence.deleted_at.is_(None),
            )
            .values(deleted_at=item.deleted_at)
        )
    return Response(status_code=204)


@router.post("/{incident_id}/evidence", response_model=EvidenceView, status_code=201)
def create_evidence(
    incident_id: UUID, body: EvidenceInput, user: CurrentUser, db: OwnerSession, response: Response
):
    service.incident_for_owner(db, user.user_id, incident_id, lock=True)
    item, created = service.insert_once(db, Evidence, user.user_id, body, incident_id)
    if not created:
        response.status_code = 200
    return EvidenceView.model_validate(item)


@router.get("/{incident_id}/evidence", response_model=Page[EvidenceView])
def list_evidence(
    incident_id: UUID,
    user: CurrentUser,
    db: OwnerSession,
    limit: PageSize = 25,
    cursor: UUID | None = None,
):
    rows = service.list_child(db, Evidence, user.user_id, incident_id, limit, cursor)
    return page(rows, limit, EvidenceView)


@router.delete("/{incident_id}/evidence/{evidence_id}", status_code=204)
def delete_evidence(incident_id: UUID, evidence_id: UUID, user: CurrentUser, db: OwnerSession):
    service.incident_for_owner(db, user.user_id, incident_id, lock=True)
    item = db.scalars(
        select(Evidence).where(
            Evidence.owner_id == user.user_id,
            Evidence.incident_id == incident_id,
            Evidence.id == evidence_id,
        )
    ).one_or_none()
    if item is None:
        raise HTTPException(404, "Evidence not found")
    if item.deleted_at is None:
        item.deleted_at = datetime.now(UTC)
    return Response(status_code=204)


@router.post("/{incident_id}/alerts", response_model=AlertView, status_code=201)
def create_alert(
    incident_id: UUID, body: AlertInput, user: CurrentUser, db: OwnerSession, response: Response
):
    item = service.incident_for_owner(db, user.user_id, incident_id, lock=True)
    if item.kind != "sos":
        raise HTTPException(409, "Alerts require an SOS incident")
    alert, created = service.insert_once(db, Alert, user.user_id, body, incident_id)
    if not created:
        response.status_code = 200
    return AlertView.model_validate(alert)


@router.get("/{incident_id}/alerts", response_model=Page[AlertView])
def list_alerts(
    incident_id: UUID,
    user: CurrentUser,
    db: OwnerSession,
    limit: PageSize = 25,
    cursor: UUID | None = None,
):
    rows = service.list_child(db, Alert, user.user_id, incident_id, limit, cursor)
    return page(rows, limit, AlertView)
