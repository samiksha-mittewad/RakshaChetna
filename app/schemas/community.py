from datetime import UTC, date, datetime
from typing import Annotated, Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

from app.schemas.incident import DeviceTime, StrictInput

ResponderRole = Literal["VOLUNTEER", "ORGANIZATION", "OFFICIAL_RESPONDER"]
RoleStatus = Literal["pending", "approved", "rejected", "suspended"]
Lat = Annotated[float, Field(ge=-90, le=90, allow_inf_nan=False)]
Lon = Annotated[float, Field(ge=-180, le=180, allow_inf_nan=False)]
ShortText = Annotated[str, Field(min_length=1, max_length=120)]


class ProfilePatch(StrictInput):
    full_name: ShortText | None = None
    photo_ref: str | None = Field(default=None, pattern=r"^[A-Za-z0-9_-][A-Za-z0-9_./-]{0,199}$")
    birth_date: date | None = None
    address: str | None = Field(default=None, max_length=300)
    locality: ShortText | None = None
    emergency_info: str | None = Field(default=None, max_length=500)
    monitoring_enabled: bool | None = None
    share_location_on_sos: bool | None = None
    allow_community_contribution: bool | None = None

    @field_validator("birth_date")
    @classmethod
    def past_birth_date(cls, value):
        if value is not None and not date(1900, 1, 1) <= value <= datetime.now(UTC).date():
            raise ValueError("Invalid birth date")
        return value


class Verification(BaseModel):
    user_id: UUID
    email: str | None
    phone: str | None
    email_verified: bool
    phone_verified: bool


class ProfileView(ProfilePatch):
    account: Verification


class RoleView(BaseModel):
    roles: list[str]
    permissions: list[str]


class ApplicationInput(StrictInput):
    role: ResponderRole
    display_name: ShortText
    locality: ShortText
    organization: str | None = Field(default=None, min_length=1, max_length=160)

    @model_validator(mode="after")
    def require_organization(self):
        if self.role != "VOLUNTEER" and not self.organization:
            raise ValueError("Organization name required")
        return self


class ApplicationView(ApplicationInput):
    model_config = ConfigDict(from_attributes=True)
    owner_id: UUID
    status: RoleStatus
    available: bool
    contact: str | None
    submitted_at: datetime


class RoleDecision(StrictInput):
    status: Literal["approved", "rejected", "suspended"]


class Availability(StrictInput):
    available: bool


class AssistanceInput(StrictInput):
    id: UUID
    incident_id: UUID | None = None
    locality: ShortText
    location_consent: bool = False
    latitude: Lat | None = None
    longitude: Lon | None = None

    @model_validator(mode="after")
    def consent_required(self):
        provided = self.latitude is not None and self.longitude is not None
        if (self.latitude is None) != (self.longitude is None) or provided != self.location_consent:
            raise ValueError("Location requires explicit consent and both coordinates")
        return self


class AssistanceView(BaseModel):
    id: UUID
    incident_id: UUID | None = None
    locality: str
    status: Literal["open", "accepted", "cancelled", "completed", "expired"]
    created_at: datetime
    expires_at: datetime
    responder_name: str | None = None
    responder_role: ResponderRole | None = None
    delivery_status: Literal["inbox_only"] = "inbox_only"
    push_status: Literal["provider_accepted", "no_provider_acceptance"] | None = None


class AssistanceAction(StrictInput):
    action: Literal["accept", "decline", "cancel", "complete"]
    role: ResponderRole | None = None


class SharedLocation(BaseModel):
    latitude: float
    longitude: float
    access_expires_at: datetime


class ContributionInput(StrictInput):
    id: UUID
    latitude: Lat
    longitude: Lon
    severity: int = Field(ge=1, le=3, strict=True)
    occurred_at: DeviceTime


ReportCategory = Literal[
    "harassment",
    "stalking",
    "threatening_behaviour",
    "poor_lighting",
    "unsafe_pedestrian_infrastructure",
    "other",
]


class CommunityContributionInput(ContributionInput):
    category: ReportCategory | None = None
    description: str | None = Field(default=None, min_length=1, max_length=500)
    private_incident_id: UUID | None = None
    incident_share_consent: bool = False

    @model_validator(mode="after")
    def require_incident_consent(self):
        if (self.private_incident_id is not None) != self.incident_share_consent:
            raise ValueError("An incident reference requires explicit sharing consent")
        if self.private_incident_id is not None and self.description is not None:
            raise ValueError("Incident-derived reports cannot include free text")
        return self


class PublicDatasetInput(ContributionInput):
    provenance: str = Field(min_length=10, max_length=500, pattern=r"^https://[^\s]+$")


class Moderation(StrictInput):
    state: Literal["approved", "rejected"]


class ContributionView(BaseModel):
    model_config = ConfigDict(from_attributes=True)
    id: UUID
    lat_cell: int
    lon_cell: int
    severity: int
    occurred_at: datetime
    state: Literal["pending", "approved", "rejected"]
    source: Literal["community", "public_dataset"]
    provenance: str | None
    category: ReportCategory | None = None
    description: str | None = None


class CellPolygon(BaseModel):
    type: Literal["Polygon"] = "Polygon"
    coordinates: list[list[tuple[float, float]]]


class RiskCell(BaseModel):
    latitude_floor: float
    longitude_floor: float
    observed_risk: Literal["elevated", "high", "insufficient_data"]
    confidence: Literal["limited", "moderate", "insufficient_data"]
    freshness: Literal["recent", "older", "insufficient_data"]
    sources: list[str]
    geometry: CellPolygon
    observation_count_band: Literal["threshold_met", "undisclosed"]
    explanation: str
    contextual_only: Literal[True] = True


class CommunityMap(BaseModel):
    coverage: str
    bounds: tuple[float, float, float, float]
    cell_degrees: float = 0.01
    window_days: int = 90
    as_of: date
    status: Literal["observations_available", "insufficient_data"]
    cells: list[RiskCell]
