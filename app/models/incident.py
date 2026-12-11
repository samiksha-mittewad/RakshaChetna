from datetime import datetime
from uuid import UUID

from sqlalchemy import (
    CheckConstraint,
    DateTime,
    Float,
    ForeignKeyConstraint,
    Index,
    String,
    Uuid,
    func,
)
from sqlalchemy.orm import Mapped, mapped_column

from app.models.base import Base


class Incident(Base):
    __tablename__ = "incidents"
    __table_args__ = (
        CheckConstraint("kind IN ('incident', 'sos')", name="incident_kind"),
        CheckConstraint(
            "risk_level IN ('unknown', 'low', 'medium', 'high', 'critical')", name="incident_risk"
        ),
        CheckConstraint("status IN ('open', 'resolved')", name="incident_status"),
        CheckConstraint(
            "(latitude IS NULL AND longitude IS NULL) OR"
            " (latitude IS NOT NULL AND longitude IS NOT NULL AND"
            " latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180)",
            name="incident_location",
        ),
        Index("ix_incidents_owner_occurred", "owner_id", "occurred_at", "id"),
    )

    owner_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    kind: Mapped[str] = mapped_column(String(8))
    occurred_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    received_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now()
    )
    risk_level: Mapped[str] = mapped_column(String(8))
    latitude: Mapped[float | None] = mapped_column(Float)
    longitude: Mapped[float | None] = mapped_column(Float)
    detection_summary: Mapped[str | None] = mapped_column(String(500))
    status: Mapped[str] = mapped_column(String(8), default="open")
    deleted_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    payload_hash: Mapped[str] = mapped_column(String(64))


class Evidence(Base):
    __tablename__ = "incident_evidence"
    __table_args__ = (
        ForeignKeyConstraint(
            ["owner_id", "incident_id"], ["incidents.owner_id", "incidents.id"], ondelete="CASCADE"
        ),
        Index("ix_evidence_parent", "owner_id", "incident_id", "id"),
        CheckConstraint("size_bytes BETWEEN 1 AND 104857600", name="evidence_size"),
        CheckConstraint(
            "(recording_origin IS NULL OR recording_origin IN ('manual','automatic'))"
            " AND (duration_ms IS NULL OR duration_ms BETWEEN 1 AND 86400000)",
            name="evidence_recording",
        ),
    )

    owner_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    incident_id: Mapped[UUID] = mapped_column(Uuid)
    media_type: Mapped[str] = mapped_column(String(32))
    size_bytes: Mapped[int]
    sha256: Mapped[str] = mapped_column(String(64))
    captured_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    recording_origin: Mapped[str | None] = mapped_column(String(9))
    duration_ms: Mapped[int | None]
    activation_reason: Mapped[str | None] = mapped_column(String(160))
    deleted_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    payload_hash: Mapped[str] = mapped_column(String(64))


class Alert(Base):
    __tablename__ = "emergency_alerts"
    __table_args__ = (
        ForeignKeyConstraint(
            ["owner_id", "incident_id"], ["incidents.owner_id", "incidents.id"], ondelete="CASCADE"
        ),
        Index("ix_alert_parent", "owner_id", "incident_id", "id"),
        CheckConstraint("channel IN ('sms', 'call', 'push')", name="alert_channel"),
        CheckConstraint("delivery_status = 'not_sent'", name="alert_delivery_status"),
    )

    owner_id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    id: Mapped[UUID] = mapped_column(Uuid, primary_key=True)
    incident_id: Mapped[UUID] = mapped_column(Uuid)
    channel: Mapped[str] = mapped_column(String(8))
    delivery_status: Mapped[str] = mapped_column(String(16), default="not_sent")
    recorded_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now()
    )
    payload_hash: Mapped[str] = mapped_column(String(64))
