from fastapi import APIRouter
from app.schemas.sensor import SensorData

router = APIRouter(
    prefix="/sensor-data",
    tags=["Sensor Data"]
)


@router.post("/")
def receive_sensor_data(data: SensorData):
    return {
        "message": "Sensor data received successfully",
        "data": data
    }