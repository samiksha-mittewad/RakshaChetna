import hashlib
import json
from datetime import UTC, datetime, timedelta
from math import floor
from pathlib import Path
from uuid import UUID

from fastapi import APIRouter, HTTPException, Request, Response
from sqlalchemy import func, select, text
from sqlalchemy.dialects.postgresql import insert

from app.api.dependencies import CurrentUser
from app.api.incident_dependencies import OwnerSession
from app.api.v1.profiles import Account
from app.api.v1.roles import Admin, Limit, Offset, audit
from app.models.community import CommunityReport, Profile
from app.models.incident import Incident
from app.schemas.community import (
    CellPolygon,
    CommunityContributionInput,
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
    category = getattr(body, "category", None)
    description = getattr(body, "description", None)
    incident_id = getattr(body, "private_incident_id", None)
    if isinstance(body, CommunityContributionInput) and not any(
        (category, description, incident_id)
    ):
        coarse = ContributionInput.model_validate(
            coarse.model_dump(include=ContributionInput.model_fields)
        )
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
    incident_key = None
    if incident_id is not None:
        exists = db.scalar(
            select(Incident.id).where(
                Incident.owner_id == owner,
                Incident.id == incident_id,
                Incident.deleted_at.is_(None),
            )
        )
        if exists is None:
            raise HTTPException(404, "Incident not found")
        incident_key = hashlib.sha256(f"{owner}:{incident_id}".encode()).hexdigest()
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
            category=category,
            description=description,
            incident_dedup_key=incident_key,
        )
        .on_conflict_do_nothing()
        .returning(CommunityReport)
    ).one_or_none()
    if row is None:
        raise HTTPException(409, "Report ID unavailable")
    return row


@router.post("/community/reports", response_model=ContributionView, status_code=201)
def contribute(
    request: Request,
    body: CommunityContributionInput,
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


def risk_cell(lat: int, lon: int, row=None) -> RiskCell:
    south, west = lat / 100, lon / 100
    north, east = (lat + 1) / 100, (lon + 1) / 100
    return RiskCell(
        latitude_floor=south,
        longitude_floor=west,
        observed_risk=row.observed_risk if row else "insufficient_data",
        confidence=row.confidence if row else "insufficient_data",
        freshness=row.freshness if row else "insufficient_data",
        sources=row.sources if row else [],
        geometry=CellPolygon(
            coordinates=[
                [(west, south), (east, south), (east, north), (west, north), (west, south)]
            ]
        ),
        observation_count_band="threshold_met" if row else "undisclosed",
        explanation=(
            "Moderated observations met the publication threshold. Severity and recency "
            "inform this experimental indicator."
            if row
            else "There are insufficient eligible observations to estimate reported risk."
        ),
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
    cells = [risk_cell(row.lat_cell, row.lon_cell, row) for row in rows]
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
    return risk_cell(lat, lon, row)


@router.get("/community/infrastructure")
def infrastructure(_user: CurrentUser):
    snapshot = Path(__file__).parents[2] / "data" / "bibvewadi-osm.json"
    if not snapshot.is_file():
        return {"status": "unavailable", "features": []}
    return {"status": "available", **json.loads(snapshot.read_text(encoding="utf-8"))}
