from datetime import date, datetime
from uuid import UUID

from sqlalchemy import (
    Boolean,
    CheckConstraint,
    DateTime,
    Float,
    ForeignKey,
    ForeignKeyConstraint,
    Index,
    String,
    func,
)
from sqlalchemy.orm import Mapped, mapped_column

from app.models.base import Base


class Profile(Base):
    __tablename__ = "user_profiles"

    owner_id: Mapped[UUID] = mapped_column(primary_key=True)
    full_name: Mapped[str | None] = mapped_column(String(120))
    photo_ref: Mapped[str | None] = mapped_column(String(200))
    birth_date: Mapped[date | None]
    address: Mapped[str | None] = mapped_column(String(300))
    locality: Mapped[str | None] = mapped_column(String(120))
    emergency_info: Mapped[str | None] = mapped_column(String(500))
    monitoring_enabled: Mapped[bool | None]
    share_location_on_sos: Mapped[bool | None]
    allow_community_contribution: Mapped[bool | None]


class RoleApplication(Base):
    __tablename__ = "role_applications"
    __table_args__ = (
        CheckConstraint(
            "role IN ('VOLUNTEER','ORGANIZATION','OFFICIAL_RESPONDER')", name="role_kind"
        ),
        CheckConstraint(
            "status IN ('pending','approved','rejected','suspended')", name="role_state"
        ),
        CheckConstraint(
            "status = 'pending' OR available = false OR status = 'approved'",
            name="role_availability",
        ),
    )

    owner_id: Mapped[UUID] = mapped_column(primary_key=True)
    role: Mapped[str] = mapped_column(String(24), primary_key=True)
    status: Mapped[str] = mapped_column(String(12), server_default="pending")
    display_name: Mapped[str] = mapped_column(String(120))
    locality: Mapped[str] = mapped_column(String(120))
    organization: Mapped[str | None] = mapped_column(String(160))
    contact: Mapped[str | None] = mapped_column(String(320))
    available: Mapped[bool] = mapped_column(Boolean, server_default="false")
    submitted_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now()
    )


class PrivilegedAudit(Base):
    __tablename__ = "privileged_audit"

    id: Mapped[UUID] = mapped_column(primary_key=True)
    actor_id: Mapped[UUID]
    target_id: Mapped[UUID]
    action: Mapped[str] = mapped_column(String(60))
    subject: Mapped[str] = mapped_column(String(36))
    recorded_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now()
    )


class AssistanceRequest(Base):
    __tablename__ = "assistance_requests"
    __table_args__ = (
        ForeignKeyConstraint(["owner_id", "incident_id"], ["incidents.owner_id", "incidents.id"]),
        CheckConstraint("status IN ('open','accepted','cancelled','completed')", name="help_state"),
        CheckConstraint(
            "(status <> 'accepted' OR responder_id IS NOT NULL) AND "
            "(status <> 'open' OR responder_id IS NULL)",
            name="help_assignment",
        ),
        CheckConstraint("expires_at > created_at", name="help_expiration"),
        Index("ix_help_coverage", "locality", "status", "expires_at", "id"),
        Index("ix_help_owner", "owner_id", "id"),
        Index("ix_help_responder", "responder_id", "id"),
    )

    id: Mapped[UUID] = mapped_column(primary_key=True)
    owner_id: Mapped[UUID]
    incident_id: Mapped[UUID | None]
    locality: Mapped[str] = mapped_column(String(120))
    status: Mapped[str] = mapped_column(String(12), server_default="open")
    responder_id: Mapped[UUID | None]
    responder_role: Mapped[str | None] = mapped_column(String(24))
    responder_name: Mapped[str | None] = mapped_column(String(120))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    payload_hash: Mapped[str] = mapped_column(String(64))


class AssistanceLocation(Base):
    __tablename__ = "assistance_locations"
    __table_args__ = (
        CheckConstraint(
            "latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180",
            name="help_location_bounds",
        ),
    )

    request_id: Mapped[UUID] = mapped_column(
        ForeignKey("assistance_requests.id", ondelete="CASCADE"), primary_key=True
    )
    latitude: Mapped[float] = mapped_column(Float)
    longitude: Mapped[float] = mapped_column(Float)


class AssistanceDecline(Base):
    __tablename__ = "assistance_declines"

    request_id: Mapped[UUID] = mapped_column(
        ForeignKey("assistance_requests.id", ondelete="CASCADE"), primary_key=True
    )
    owner_id: Mapped[UUID] = mapped_column(primary_key=True)


class CommunityReport(Base):
    __tablename__ = "community_reports"
    __table_args__ = (
        CheckConstraint("state IN ('pending','approved','rejected')", name="community_state"),
        CheckConstraint("severity BETWEEN 1 AND 3", name="community_severity"),
        CheckConstraint(
            "lat_cell BETWEEN -9000 AND 8999 AND lon_cell BETWEEN -18000 AND 17999",
            name="community_cell",
        ),
        CheckConstraint("source IN ('community','public_dataset')", name="community_source"),
        CheckConstraint(
            "source <> 'public_dataset' OR provenance IS NOT NULL", name="community_provenance"
        ),
        CheckConstraint(
            "category IN ('harassment','stalking','threatening_behaviour','poor_lighting',"
            "'unsafe_pedestrian_infrastructure','other')",
            name="community_category",
        ),
        CheckConstraint(
            "incident_dedup_key IS NULL OR (source = 'community' AND description IS NULL)",
            name="community_incident_privacy",
        ),
        Index("ix_community_incident_dedup", "incident_dedup_key", unique=True),
        Index("ix_community_moderation", "state", "id"),
    )

    id: Mapped[UUID] = mapped_column(primary_key=True)
    owner_id: Mapped[UUID]
    lat_cell: Mapped[int]
    lon_cell: Mapped[int]
    severity: Mapped[int]
    occurred_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    reviewed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    source: Mapped[str] = mapped_column(String(24), server_default="community")
    provenance: Mapped[str | None] = mapped_column(String(500))
    state: Mapped[str] = mapped_column(String(10), server_default="pending")
    payload_hash: Mapped[str] = mapped_column(String(64))
    category: Mapped[str | None] = mapped_column(String(40))
    description: Mapped[str | None] = mapped_column(String(500))
    incident_dedup_key: Mapped[str | None] = mapped_column(String(64))
