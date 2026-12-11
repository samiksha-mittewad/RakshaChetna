from datetime import datetime
from uuid import UUID

from sqlalchemy import DateTime, ForeignKey, Index, String
from sqlalchemy.orm import Mapped, mapped_column

from app.models.base import Base


class PushDevice(Base):
    __tablename__ = "push_devices"
    __table_args__ = (Index("ix_push_devices_owner", "owner_id"),)

    installation_id: Mapped[UUID] = mapped_column(primary_key=True)
    binding_id: Mapped[UUID] = mapped_column(unique=True)
    owner_id: Mapped[UUID]
    generation: Mapped[UUID]
    token: Mapped[str] = mapped_column(String(1024), unique=True)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class PushDelivery(Base):
    __tablename__ = "push_deliveries"
    __table_args__ = (Index("ix_push_deliveries_queue", "state", "available_at"),)

    request_id: Mapped[UUID] = mapped_column(
        ForeignKey("assistance_requests.id", ondelete="CASCADE"), primary_key=True
    )
    installation_id: Mapped[UUID] = mapped_column(primary_key=True)
    generation: Mapped[UUID]
    state: Mapped[str] = mapped_column(String(16))
    attempts: Mapped[int]
    available_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
