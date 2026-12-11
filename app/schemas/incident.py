from datetime import UTC, datetime, timedelta
from typing import Annotated, Literal
from uuid import UUID

from pydantic import (
    AfterValidator,
    AwareDatetime,
    BaseModel,
    ConfigDict,
    Field,
    model_validator,
)

Risk = Literal["unknown", "low", "medium", "high", "critical"]
IncidentStatus = Literal["open", "resolved"]
AlertChannel = Literal["sms", "call", "push"]
MediaType = Literal["audio/wav", "audio/mp4", "image/jpeg", "image/png", "video/mp4"]


def normalize_timestamp(value: datetime) -> datetime:
    value = value.astimezone(UTC)
    if value < datetime(2000, 1, 1, tzinfo=UTC) or value > datetime.now(UTC) + timedelta(minutes=5):
        raise ValueError("Timestamp outside supported range")
    return value


DeviceTime = Annotated[AwareDatetime, AfterValidator(normalize_timestamp)]


class StrictInput(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)


class IncidentInput(StrictInput):
    id: UUID
    kind: Literal["incident", "sos"] = "incident"
    occurred_at: DeviceTime
    risk_level: Risk = "unknown"
    latitude: float | None = Field(default=None, ge=-90, le=90, allow_inf_nan=False)
    longitude: float | None = Field(default=None, ge=-180, le=180, allow_inf_nan=False)
    detection_summary: str | None = Field(default=None, min_length=1, max_length=500)

    @model_validator(mode="after")
    def validate_location(self):
        if (self.latitude is None) != (self.longitude is None):
            raise ValueError("Supply both latitude and longitude or neither")
        return self


class IncidentUpdate(StrictInput):
    status: IncidentStatus


class IncidentView(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    kind: Literal["incident", "sos"]
    occurred_at: datetime
    received_at: datetime
    risk_level: Risk
    latitude: float | None
    longitude: float | None
    detection_summary: str | None
    status: IncidentStatus


class EvidenceInput(StrictInput):
    id: UUID
    media_type: MediaType
    size_bytes: int = Field(ge=1, le=104857600, strict=True)
    sha256: str = Field(pattern=r"^[0-9a-f]{64}$")
    captured_at: DeviceTime
    recording_origin: Literal["manual", "automatic"] | None = None
    duration_ms: int | None = Field(default=None, ge=1, le=86400000, strict=True)
    activation_reason: str | None = Field(default=None, min_length=1, max_length=160)


class EvidenceView(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    incident_id: UUID
    media_type: MediaType
    size_bytes: int
    sha256: str
    captured_at: datetime
    recording_origin: Literal["manual", "automatic"] | None = None
    duration_ms: int | None = None
    activation_reason: str | None = None


class AlertInput(StrictInput):
    id: UUID
    channel: AlertChannel


class AlertView(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    incident_id: UUID
    channel: AlertChannel
    delivery_status: Literal["not_sent"]
    recorded_at: datetime


class Page[T](BaseModel):
    items: list[T]
    next_cursor: UUID | None


class IncidentError(BaseModel):
    detail: str


class IncidentReport(BaseModel):
    days: int
    total: int
    by_kind: dict[str, int]
    by_risk: dict[str, int]


class HeatCell(BaseModel):
    latitude_floor: float
    longitude_floor: float
    count: int


class HeatMap(BaseModel):
    days: int
    cell_degrees: float = 0.1
    minimum_count: int = 3
    cells: list[HeatCell]
    truncated: bool
