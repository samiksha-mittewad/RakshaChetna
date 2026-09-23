from fastapi import APIRouter, Depends
from sqlalchemy.orm import Session

from app.database import get_db
from app.models.incident import Incident
from app.schemas.incident import IncidentCreate


router = APIRouter(
    prefix="/incidents",
    tags=["Incidents"]
)


@router.post("/")
def create_incident(
    incident: IncidentCreate,
    db: Session = Depends(get_db)
):
    new_incident = Incident(
        risk_score=incident.risk_score,
        severity=incident.severity,
        latitude=incident.latitude,
        longitude=incident.longitude
    )

    db.add(new_incident)
    db.commit()
    db.refresh(new_incident)

    return {
        "message": "Incident created successfully",
        "incident": {
            "id": new_incident.id,
            "risk_score": new_incident.risk_score,
            "severity": new_incident.severity,
            "latitude": new_incident.latitude,
            "longitude": new_incident.longitude
        }
    }


@router.get("/")
def get_incidents(
    db: Session = Depends(get_db)
):
    incidents = db.query(Incident).all()

    return {
        "incidents": [
            {
                "id": incident.id,
                "risk_score": incident.risk_score,
                "severity": incident.severity,
                "latitude": incident.latitude,
                "longitude": incident.longitude
            }
            for incident in incidents
        ]
    }