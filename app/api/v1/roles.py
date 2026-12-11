from datetime import UTC, datetime
from typing import Annotated
from uuid import UUID, uuid4

from fastapi import APIRouter, Depends, HTTPException, Query, Request
from sqlalchemy import select
from sqlalchemy.dialects.postgresql import insert

from app.api.dependencies import CurrentUser
from app.api.incident_dependencies import OwnerSession
from app.api.v1.profiles import Account
from app.models.community import PrivilegedAudit, RoleApplication
from app.schemas.community import (
    ApplicationInput,
    ApplicationView,
    Availability,
    ResponderRole,
    RoleDecision,
    RoleStatus,
    RoleView,
)
from app.services.auth import VerifiedUser

router = APIRouter(tags=["Roles"])
Limit = Annotated[int, Query(ge=1, le=100)]
Offset = Annotated[int, Query(ge=0, le=10000)]


def require_admin(request: Request, user: CurrentUser):
    if user.user_id not in request.app.state.admin_user_ids:
        raise HTTPException(403, "Administrator required")
    return user


Admin = Annotated[VerifiedUser, Depends(require_admin)]


def audit(db, actor, target, action, subject):
    db.add(
        PrivilegedAudit(
            id=uuid4(),
            actor_id=actor,
            target_id=target,
            action=action,
            subject=subject,
            recorded_at=datetime.now(UTC),
        )
    )


def get_application(db, owner, role, *, lock=False):
    query = select(RoleApplication).where(
        RoleApplication.owner_id == owner, RoleApplication.role == role
    )
    item = db.scalars(query.with_for_update() if lock else query).one_or_none()
    if item is None:
        raise HTTPException(404, "Role application not found")
    return item


@router.get("/roles/me", response_model=RoleView)
def my_roles(request: Request, user: CurrentUser, db: OwnerSession):
    approved = db.scalars(
        select(RoleApplication.role)
        .where(RoleApplication.owner_id == user.user_id, RoleApplication.status == "approved")
        .order_by(RoleApplication.role)
    ).all()
    roles = ["USER", *approved]
    permissions = ["profile:own", "incidents:own", "assistance:request", "community:read"]
    if approved:
        permissions.extend(["assistance:respond", "responder:availability"])
    if user.user_id in request.app.state.admin_user_ids:
        roles.append("ADMIN")
        permissions.extend(["roles:review", "community:moderate", "community:ingest"])
    return RoleView(roles=roles, permissions=permissions)


@router.post("/roles/applications", response_model=ApplicationView, status_code=201)
def apply_for_role(body: ApplicationInput, user: CurrentUser, account: Account, db: OwnerSession):
    contact = (
        account.email
        if account.email_verified
        else (account.phone if account.phone_verified else None)
    )
    values = body.model_dump() | {"locality": body.locality.casefold()}
    item = db.scalars(
        insert(RoleApplication)
        .values(owner_id=user.user_id, contact=contact, **values)
        .on_conflict_do_nothing(index_elements=["owner_id", "role"])
        .returning(RoleApplication)
    )
    if (row := item.one_or_none()) is None:
        raise HTTPException(409, "An application already exists for this role")
    return ApplicationView.model_validate(row)


@router.get("/roles/applications", response_model=list[ApplicationView])
def my_applications(user: CurrentUser, db: OwnerSession):
    return db.scalars(
        select(RoleApplication)
        .where(RoleApplication.owner_id == user.user_id)
        .order_by(RoleApplication.role)
    ).all()


@router.patch("/roles/{role}/availability", response_model=ApplicationView)
def availability(role: ResponderRole, body: Availability, user: CurrentUser, db: OwnerSession):
    item = get_application(db, user.user_id, role)
    if item.status != "approved":
        raise HTTPException(403, "Approved responder role required")
    item.available = body.available
    return ApplicationView.model_validate(item)


@router.get("/admin/role-applications", response_model=list[ApplicationView])
def review_queue(
    _admin: Admin,
    db: OwnerSession,
    status: RoleStatus = "pending",
    limit: Limit = 25,
    offset: Offset = 0,
):
    return db.scalars(
        select(RoleApplication)
        .where(RoleApplication.status == status)
        .order_by(RoleApplication.submitted_at, RoleApplication.owner_id, RoleApplication.role)
        .limit(limit)
        .offset(offset)
    ).all()


@router.patch("/admin/role-applications/{owner_id}/{role}", response_model=ApplicationView)
def review(owner_id: UUID, role: ResponderRole, body: RoleDecision, admin: Admin, db: OwnerSession):
    if owner_id == admin.user_id:
        raise HTTPException(403, "Cannot review your own application")
    item = get_application(db, owner_id, role, lock=True)
    if item.status == body.status:
        return ApplicationView.model_validate(item)
    if body.status == "suspended" and item.status != "approved":
        raise HTTPException(409, "Only an approved role can be suspended")
    item.status = body.status
    item.available = False
    audit(db, admin.user_id, owner_id, f"role:{body.status}", role)
    return ApplicationView.model_validate(item)
