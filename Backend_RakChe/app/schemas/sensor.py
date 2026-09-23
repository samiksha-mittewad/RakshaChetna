from pydantic import BaseModel


class SensorData(BaseModel):
    heart_rate: float
    voice_stress: float
    movement_score: float
    location_risk: float
    activity: str