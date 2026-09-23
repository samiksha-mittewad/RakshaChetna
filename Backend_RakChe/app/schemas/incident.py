from pydantic import BaseModel


class IncidentCreate(BaseModel):
    risk_score: float
    severity: str
    latitude: float | None = None
    longitude: float | None = None