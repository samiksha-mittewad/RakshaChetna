from pydantic import BaseModel


class RiskResult(BaseModel):
    risk_score: float
    severity: str