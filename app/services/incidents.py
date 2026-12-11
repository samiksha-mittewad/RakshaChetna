import hashlib
from datetime import UTC, datetime, timedelta
from uuid import UUID

from fastapi import HTTPException
from pydantic import BaseModel
from sqlalchemy import func, select, tuple_
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.orm import Session

from app.models.incident import Alert, Evidence, Incident
from app.schemas.incident import EvidenceInput, HeatCell, HeatMap, IncidentReport


def payload_hash(data: BaseModel, parent: UUID | None = None) -> str:
    exclude = set()
    if isinstance(data, EvidenceInput):
        # Old rows were hashed before these optional keys existed.
        exclude = {
            name
            for name in ("recording_origin", "duration_ms", "activation_reason")
            if getattr(data, name) is None
        }
    return hashlib.sha256(f"{parent}:{data.model_dump_json(exclude=exclude)}".encode()).hexdigest()


def insert_once[T: (Incident, Evidence, Alert)](
    db: Session, model: type[T], owner: UUID, data: BaseModel, parent: UUID | None = None
) -> tuple[T, bool]:
    fields = data.model_dump()
    digest = payload_hash(data, parent)
    values = dict(fields, owner_id=owner, payload_hash=digest)
    if parent is not None:
        values["incident_id"] = parent
    query = (
        insert(model)
        .values(**values)
        .on_conflict_do_nothing(index_elements=["owner_id", "id"])
        .returning(model)
    )
    created = db.scalars(query).one_or_none()
    if created is not None:
        return created, True
    current = db.scalars(
        select(model).where(model.owner_id == owner, model.id == fields["id"])
    ).one()
    if current.payload_hash != digest:
        raise HTTPException(409, "ID already used with a different payload")
    if getattr(current, "deleted_at", None) is not None:
        raise HTTPException(410, "Item was deleted")
    return current, False


def incident_for_owner(db: Session, owner: UUID, item_id: UUID, *, lock=False) -> Incident:
    query = select(Incident).where(
        Incident.owner_id == owner, Incident.id == item_id, Incident.deleted_at.is_(None)
    )
    if lock:
        query = query.with_for_update()
    incident = db.scalars(query).one_or_none()
    if incident is None:
        raise HTTPException(404, "Incident not found")
    return incident


def list_incidents(db: Session, owner: UUID, limit: int, before: UUID | None):
    query = select(Incident).where(Incident.owner_id == owner, Incident.deleted_at.is_(None))
    if before is not None:
        anchor = db.scalars(
            select(Incident).where(Incident.owner_id == owner, Incident.id == before)
        ).one_or_none()
        if anchor is None:
            raise HTTPException(400, "Invalid pagination cursor")
        query = query.where(
            tuple_(Incident.occurred_at, Incident.id) < (anchor.occurred_at, anchor.id)
        )
    return db.scalars(
        query.order_by(Incident.occurred_at.desc(), Incident.id.desc()).limit(limit + 1)
    ).all()


def list_child[T: (Evidence, Alert)](
    db: Session, model: type[T], owner: UUID, incident_id: UUID, limit: int, before: UUID | None
):
    incident_for_owner(db, owner, incident_id)
    query = select(model).where(model.owner_id == owner, model.incident_id == incident_id)
    if model is Evidence:
        query = query.where(Evidence.deleted_at.is_(None))
    if before is not None:
        query = query.where(model.id > before)
    return db.scalars(query.order_by(model.id).limit(limit + 1)).all()


def report(db: Session, owner: UUID, days: int) -> IncidentReport:
    rows = db.execute(
        select(Incident.kind, Incident.risk_level, func.count())
        .where(
            Incident.owner_id == owner,
            Incident.deleted_at.is_(None),
            Incident.occurred_at >= datetime.now(UTC) - timedelta(days=days),
        )
        .group_by(Incident.kind, Incident.risk_level)
    )
    result = IncidentReport(days=days, total=0, by_kind={}, by_risk={})
    for kind, risk, count in rows:
        result.total += count
        result.by_kind[kind] = result.by_kind.get(kind, 0) + count
        result.by_risk[risk] = result.by_risk.get(risk, 0) + count
    return result


def heat_map(db: Session, owner: UUID, days: int) -> HeatMap:
    lat = func.pg_catalog.floor(Incident.latitude * 10)
    lon = func.pg_catalog.floor(Incident.longitude * 10)
    count = func.count()
    rows = db.execute(
        select(lat, lon, count)
        .where(
            Incident.owner_id == owner,
            Incident.deleted_at.is_(None),
            Incident.occurred_at >= datetime.now(UTC) - timedelta(days=days),
            Incident.latitude.is_not(None),
            Incident.longitude.is_not(None),
            Incident.risk_level.in_(("high", "critical")),
        )
        .group_by(lat, lon)
        .having(count >= 3)
        .order_by(count.desc(), lat, lon)
        .limit(201)
    ).all()
    return HeatMap(
        days=days,
        cells=[
            HeatCell(latitude_floor=x / 10, longitude_floor=y / 10, count=n)
            for x, y, n in rows[:200]
        ],
        truncated=len(rows) > 200,
    )
