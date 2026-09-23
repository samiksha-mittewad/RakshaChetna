from fastapi import APIRouter
from app.schemas.sensor import SensorData

router = APIRouter(
    prefix="/risk",
    tags=["Risk Assessment"]
)


@router.post("/")
def calculate_risk(data: SensorData):

    risk_score = (
        data.voice_stress * 0.30
        + data.movement_score * 0.20
        + data.location_risk * 0.20
        + min(data.heart_rate / 150, 1) * 0.30
    )

    if risk_score >= 0.80:
        severity = "CRITICAL"
    elif risk_score >= 0.60:
        severity = "HIGH"
    elif risk_score >= 0.40:
        severity = "MEDIUM"
    else:
        severity = "LOW"

    return {
        "risk_score": round(risk_score, 2),
        "severity": severity
    }