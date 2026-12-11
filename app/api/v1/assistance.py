from datetime import UTC, datetime, timedelta
from uuid import UUID

from fastapi import APIRouter, HTTPException, Response
from sqlalchemy import delete, func, or_, select, text
from sqlalchemy.dialects.postgresql import insert

from app.api.dependencies import CurrentUser
from app.api.incident_dependencies import OwnerSession
from app.api.v1.roles import Limit, Offset
from app.models.community import (
    AssistanceDecline,
    AssistanceLocation,
    AssistanceRequest,
    RoleApplication,
)
from app.schemas.community import AssistanceAction, AssistanceInput, AssistanceView, SharedLocation
from app.services.incidents import incident_for_owner, payload_hash

router = APIRouter(prefix="/assistance", tags=["Assistance"])


def view(row, user_id):
    status = row.status
    if status in {"open", "accepted"} and row.expires_at <= datetime.now(UTC):
        status = "expired"
    return AssistanceView(
        id=row.id,
        incident_id=row.incident_id if row.owner_id == user_id else None,
        locality=row.locality,
        status=status,
        created_at=row.created_at,
        expires_at=row.expires_at,
        responder_name=row.responder_name,
        responder_role=row.responder_role,
    )


def request_by_id(db, request_id, *, lock=False):
    query = select(AssistanceRequest).where(AssistanceRequest.id == request_id)
    row = db.scalars(query.with_for_update() if lock else query).one_or_none()
    if row is None:
        raise HTTPException(404, "Assistance request unavailable")
    return row


def eligible_role(db, owner, locality, role=None, *, available=True, lock=False):
    query = select(RoleApplication).where(
        RoleApplication.owner_id == owner,
        RoleApplication.status == "approved",
    )
    if locality is not None:
        query = query.where(RoleApplication.locality == locality)
    if role is not None:
        query = query.where(RoleApplication.role == role)
    if available:
        query = query.where(RoleApplication.available.is_(True))
    query = query.order_by(RoleApplication.role).limit(1)
    row = db.scalars(query.with_for_update(read=True) if lock else query).one_or_none()
    if row is None:
        raise HTTPException(403, "An eligible approved responder role is required")
    return row


@router.post("/requests", response_model=AssistanceView, status_code=201)
def create_request(body: AssistanceInput, user: CurrentUser, db: OwnerSession, response: Response):
    now = datetime.now(UTC)
    db.execute(
        select(
            func.pg_catalog.pg_advisory_xact_lock(
                func.pg_catalog.hashtextextended(f"assistance:{user.user_id}", 0)
            )
        )
    )
    digest = payload_hash(body)
    existing = db.scalars(
        select(AssistanceRequest).where(
            AssistanceRequest.id == body.id, AssistanceRequest.owner_id == user.user_id
        )
    ).one_or_none()
    if existing is not None:
        if existing.payload_hash != digest:
            raise HTTPException(409, "Request ID already used with different data")
        response.status_code = 200
        return view(existing, user.user_id)
    if body.incident_id is not None:
        incident = incident_for_owner(db, user.user_id, body.incident_id, lock=True)
        if incident.kind != "sos":
            raise HTTPException(422, "Assistance can only reference an SOS incident")
        active = db.scalar(
            select(AssistanceRequest.id)
            .where(
                AssistanceRequest.owner_id == user.user_id,
                AssistanceRequest.incident_id == incident.id,
                AssistanceRequest.status.in_(("open", "accepted")),
                AssistanceRequest.expires_at > now,
            )
            .limit(1)
        )
        if active is not None:
            raise HTTPException(409, "This SOS already has an active assistance request")
    count = db.scalar(
        select(func.count())
        .select_from(AssistanceRequest)
        .where(
            AssistanceRequest.owner_id == user.user_id,
            AssistanceRequest.created_at > now - timedelta(minutes=10),
        )
    )
    if count >= 3:
        raise HTTPException(429, "Assistance request limit reached", {"Retry-After": "600"})
    row = db.scalars(
        insert(AssistanceRequest)
        .values(
            id=body.id,
            owner_id=user.user_id,
            incident_id=body.incident_id,
            locality=body.locality.casefold(),
            status="open",
            created_at=now,
            expires_at=now + timedelta(minutes=30),
            payload_hash=digest,
        )
        .on_conflict_do_nothing(index_elements=["id"])
        .returning(AssistanceRequest)
    ).one_or_none()
    if row is None:
        raise HTTPException(409, "Request ID unavailable")
    if body.location_consent:
        db.add(
            AssistanceLocation(
                request_id=row.id,
                latitude=body.latitude,
                longitude=body.longitude,
            )
        )
    return view(row, user.user_id)


@router.get("/inbox", response_model=list[AssistanceView])
def inbox(user: CurrentUser, db: OwnerSession, limit: Limit = 25, offset: Offset = 0):
    coverage = select(RoleApplication.locality).where(
        RoleApplication.owner_id == user.user_id,
        RoleApplication.status == "approved",
        RoleApplication.available.is_(True),
    )
    eligible_role(db, user.user_id, None, available=False)
    declined = select(AssistanceDecline.request_id).where(
        AssistanceDecline.owner_id == user.user_id
    )
    rows = db.scalars(
        select(AssistanceRequest)
        .where(
            AssistanceRequest.owner_id != user.user_id,
            AssistanceRequest.status == "open",
            AssistanceRequest.expires_at > datetime.now(UTC),
            AssistanceRequest.locality.in_(coverage),
            AssistanceRequest.id.not_in(declined),
        )
        .order_by(AssistanceRequest.created_at.desc(), AssistanceRequest.id)
        .limit(limit)
        .offset(offset)
    )
    return [view(row, user.user_id) for row in rows]


@router.get("/requests", response_model=list[AssistanceView])
def list_requests(user: CurrentUser, db: OwnerSession, limit: Limit = 25, offset: Offset = 0):
    rows = db.scalars(
        select(AssistanceRequest)
        .where(
            or_(
                AssistanceRequest.owner_id == user.user_id,
                AssistanceRequest.responder_id == user.user_id,
            )
        )
        .order_by(AssistanceRequest.created_at.desc(), AssistanceRequest.id)
        .limit(limit)
        .offset(offset)
    )
    return [view(row, user.user_id) for row in rows]


@router.get("/requests/{request_id}", response_model=AssistanceView)
def get_request(request_id: UUID, user: CurrentUser, db: OwnerSession):
    row = request_by_id(db, request_id)
    result = view(row, user.user_id)
    if row.owner_id == user.user_id:
        result.push_status = db.scalar(
            text("SELECT raksha_backend.push_status(:request_id)"), {"request_id": request_id}
        )
    return result


@router.post("/requests/{request_id}/actions", response_model=AssistanceView)
def update_request(request_id: UUID, body: AssistanceAction, user: CurrentUser, db: OwnerSession):
    row = request_by_id(db, request_id, lock=True)
    owner = row.owner_id == user.user_id
    responder = row.responder_id == user.user_id
    if row.expires_at <= datetime.now(UTC):
        raise HTTPException(409, "Assistance request expired")
    if body.action in {"accept", "decline"}:
        if owner:
            raise HTTPException(403, "Cannot respond to your own request")
        if body.action == "accept" and responder and row.status == "accepted":
            eligible_role(db, user.user_id, None, row.responder_role, available=False)
            return view(row, user.user_id)
        if row.status != "open":
            raise HTTPException(409, "Request no longer open")
        role = eligible_role(db, user.user_id, row.locality, body.role, lock=True)
        decline = db.get(AssistanceDecline, (row.id, user.user_id))
        if body.action == "decline":
            db.execute(
                insert(AssistanceDecline)
                .values(
                    request_id=row.id,
                    owner_id=user.user_id,
                )
                .on_conflict_do_nothing()
            )
        elif decline is not None:
            raise HTTPException(409, "You declined this request")
        else:
            row.status = "accepted"
            row.responder_id = user.user_id
            row.responder_role = role.role
            row.responder_name = role.display_name
    elif body.action == "cancel":
        if not owner:
            raise HTTPException(403, "Only the requester can cancel")
        if row.status == "completed":
            raise HTTPException(409, "Assistance already completed")
        row.status = "cancelled"
    else:
        if not owner:
            if not responder:
                raise HTTPException(403, "Only participants can complete assistance")
            eligible_role(db, user.user_id, None, row.responder_role, available=False)
        if row.status not in {"accepted", "completed"}:
            raise HTTPException(409, "Only accepted assistance can be completed")
        row.status = "completed"
    if owner and row.status in {"cancelled", "completed"}:
        remove_location(request_id, user, db)
    return view(row, user.user_id)


@router.get("/requests/{request_id}/location", response_model=SharedLocation)
def shared_location(request_id: UUID, user: CurrentUser, db: OwnerSession):
    row = request_by_id(db, request_id)
    if row.responder_id != user.user_id or row.status != "accepted":
        raise HTTPException(404, "Shared location unavailable")
    location = db.get(AssistanceLocation, request_id)
    if location is None or row.expires_at <= datetime.now(UTC):
        raise HTTPException(404, "Shared location unavailable")
    return SharedLocation(
        latitude=location.latitude, longitude=location.longitude, access_expires_at=row.expires_at
    )


@router.delete("/requests/{request_id}/location", status_code=204)
def remove_location(request_id: UUID, user: CurrentUser, db: OwnerSession):
    row = request_by_id(db, request_id, lock=True)
    if row.owner_id != user.user_id:
        raise HTTPException(404, "Assistance request unavailable")
    db.execute(delete(AssistanceLocation).where(AssistanceLocation.request_id == request_id))
    return Response(status_code=204)
