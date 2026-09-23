from fastapi import FastAPI

from app.database import Base, engine
from app.models.incident import Incident

from app.routes import sensor
from app.routes import risk
from app.routes import incidents

Base.metadata.create_all(bind=engine)

app = FastAPI(
    title="RakshaChetna Backend",
    description="Backend API for the RakshaChetna Women's Safety System",
    version="1.0.0"
)


@app.get("/")
def home():
    return {
        "message": "RakshaChetna Backend is running!"
    }


app.include_router(sensor.router)
app.include_router(risk.router)
app.include_router(incidents.router)