from datetime import UTC, datetime, timedelta
from math import floor
from uuid import UUID

from fastapi import APIRouter, HTTPException, Request, Response
from sqlalchemy import func, select, text
from sqlalchemy.dialects.postgresql import insert

from app.api.dependencies import CurrentUser
from app.api.incident_dependencies import OwnerSession
from app.api.v1.profiles import Account
from app.api.v1.roles import Admin, Limit, Offset, audit
from app.models.community import CommunityReport, Profile
from app.schemas.community import (
    CommunityMap,
    ContributionInput,
    ContributionView,
    Lat,
    Lon,
    Moderation,
    PublicDatasetInput,
    RiskCell,
)
from app.services.incidents import payload_hash

router = APIRouter(tags=["Community safety"])


def cell_for(request, latitude, longitude):
    south, west, north, east = request.app.state.community_bounds
    if not (south <= latitude < north and west <= longitude < east):
        raise HTTPException(422, "Location outside community map coverage")
    return floor(round(latitude * 100, 10)), floor(round(longitude * 100, 10))


def submit(request, db, owner, body, response, source):
    lat, lon = cell_for(request, body.latitude, body.longitude)
    if body.occurred_at < datetime.now(UTC) - timedelta(days=90):
        raise HTTPException(422, "Report outside the supported observation window")
    # Hash the stored coarse payload, so exact coordinates never persist, even in a digest.
    coarse = body.model_copy(update={"latitude": lat / 100, "longitude": lon / 100})
    digest = payload_hash(coarse)
    db.execute(
        select(
            func.pg_catalog.pg_advisory_xact_lock(
                func.pg_catalog.hashtextextended(f"community:{owner}", 0)
            )
        )
    )
    existing = db.scalars(
        select(CommunityReport).where(
            CommunityReport.id == body.id, CommunityReport.owner_id == owner
        )
    ).one_or_none()
    if existing is not None:
        if existing.payload_hash != digest or existing.source != source:
            raise HTTPException(409, "Report ID already used with different data")
        response.status_code = 200
        return existing
    if source == "community":
        count = db.scalar(
            select(func.count())
            .select_from(CommunityReport)
            .where(
                CommunityReport.owner_id == owner,
                CommunityReport.source == source,
                CommunityReport.id != body.id,
            )
        )
        # A finite prototype account quota also bounds manual moderation load.
        if count >= 100:
            raise HTTPException(409, "Community report quota reached")
    row = db.scalars(
        insert(CommunityReport)
        .values(
            id=body.id,
            owner_id=owner,
            lat_cell=lat,
            lon_cell=lon,
            severity=body.severity,
            occurred_at=body.occurred_at,
            source=source,
            provenance=getattr(body, "provenance", None),
            payload_hash=digest,
        )
        .on_conflict_do_nothing(index_elements=["id"])
        .returning(CommunityReport)
    ).one_or_none()
    if row is None:
        raise HTTPException(409, "Report ID unavailable")
    return row


@router.post("/community/reports", response_model=ContributionView, status_code=201)
def contribute(
    request: Request,
    body: ContributionInput,
    account: Account,
    db: OwnerSession,
    response: Response,
):
    if not (account.email_verified or account.phone_verified):
        raise HTTPException(403, "A verified contact is required")
    consent = db.scalar(
        select(Profile.allow_community_contribution).where(Profile.owner_id == account.user_id)
    )
    if consent is False:
        raise HTTPException(403, "Community contributions are disabled in your privacy settings")
    return submit(request, db, account.user_id, body, response, "community")


@router.get("/community/reports", response_model=list[ContributionView])
def own_reports(user: CurrentUser, db: OwnerSession, limit: Limit = 25, offset: Offset = 0):
    return db.scalars(
        select(CommunityReport)
        .where(CommunityReport.owner_id == user.user_id)
        .order_by(CommunityReport.id)
        .limit(limit)
        .offset(offset)
    ).all()


@router.post("/admin/community/import", response_model=ContributionView, status_code=201)
def ingest(
    request: Request, body: PublicDatasetInput, admin: Admin, db: OwnerSession, response: Response
):
    row = submit(request, db, admin.user_id, body, response, "public_dataset")
    if response.status_code != 200:
        audit(db, admin.user_id, admin.user_id, "community:import", str(row.id))
    return row


@router.get("/admin/community/reports", response_model=list[ContributionView])
def moderation_queue(_admin: Admin, db: OwnerSession, limit: Limit = 25, offset: Offset = 0):
    return db.scalars(
        select(CommunityReport)
        .where(CommunityReport.state == "pending")
        .order_by(CommunityReport.id)
        .limit(limit)
        .offset(offset)
    ).all()


@router.patch("/admin/community/reports/{report_id}", response_model=ContributionView)
def moderate(report_id: UUID, body: Moderation, admin: Admin, db: OwnerSession):
    row = db.scalars(
        select(CommunityReport).where(CommunityReport.id == report_id).with_for_update()
    ).one_or_none()
    if row is None:
        raise HTTPException(404, "Report not found")
    if row.owner_id == admin.user_id:
        raise HTTPException(403, "Cannot moderate your own report")
    if row.state != body.state:
        row.state = body.state
        row.reviewed_at = datetime.now(UTC)
        audit(db, admin.user_id, row.owner_id, f"community:{body.state}", str(row.id))
    return row


def risk_cell(row) -> RiskCell:
    return RiskCell(
        latitude_floor=row.lat_cell / 100,
        longitude_floor=row.lon_cell / 100,
        observed_risk=row.observed_risk,
        confidence=row.confidence,
        freshness=row.freshness,
        sources=row.sources,
    )


@router.get("/community/heat-map", response_model=CommunityMap)
def community_map(request: Request, db: OwnerSession):
    south, west, north, east = request.app.state.community_bounds
    rows = db.execute(
        text("""
        SELECT * FROM raksha_backend.community_aggregate()
        WHERE lat_cell BETWEEN :south AND :north AND lon_cell BETWEEN :west AND :east
        ORDER BY lat_cell, lon_cell
    """),
        {
            "south": round(south * 100),
            "north": round(north * 100) - 1,
            "west": round(west * 100),
            "east": round(east * 100) - 1,
        },
    )
    cells = [risk_cell(row) for row in rows]
    return CommunityMap(
        coverage=request.app.state.community_coverage_name,
        bounds=(south, west, north, east),
        as_of=datetime.now(UTC).date(),
        status="observations_available" if cells else "insufficient_data",
        cells=cells,
    )


@router.get("/community/area-risk", response_model=RiskCell)
def area_risk(request: Request, latitude: Lat, longitude: Lon, db: OwnerSession):
    lat, lon = cell_for(request, latitude, longitude)
    row = db.execute(
        text("""
        SELECT * FROM raksha_backend.community_aggregate()
        WHERE lat_cell=:lat AND lon_cell=:lon
    """),
        {"lat": lat, "lon": lon},
    ).one_or_none()
    if row:
        return risk_cell(row)
    return RiskCell(
        latitude_floor=lat / 100,
        longitude_floor=lon / 100,
        observed_risk="insufficient_data",
        confidence="insufficient_data",
        freshness="insufficient_data",
        sources=[],
    )
