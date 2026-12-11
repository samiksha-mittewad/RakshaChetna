"""Local FastAPI service for processed RakshaChetna V2 observations."""
import json
import math
import time
from collections import OrderedDict
from contextlib import asynccontextmanager
from pathlib import Path
from threading import RLock
from typing import Annotated, Literal

from fastapi import FastAPI, HTTPException, Path as PathParam, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import AfterValidator, BaseModel, ConfigDict, Field, create_model

from .risk_engine import MODALITY_FEATURES, RESPONSE_CONFIG, ContinuousRiskEngine, RiskPredictor

DEPLOYMENT = Path(__file__).resolve().parent
MODEL = DEPLOYMENT.parent / "models" / "rakshachetna_risk_model_v2.joblib"
SCHEMA = DEPLOYMENT / "final_fusion_schema_v2.json"
SCENARIOS = DEPLOYMENT / "demo_scenarios.json"
SESSION_PATTERN = r"^[A-Za-z0-9_-]{1,64}$"
MAX_SESSIONS = 128
SIMULATION = {"simulation_only": True, "external_alert_sent": False}

Unit = Annotated[float, Field(strict=True, ge=0, le=1)]
Bpm = Annotated[float, Field(strict=True, ge=20, le=250)]


def binary(value: float) -> float:
    if value not in (0, 1):
        raise ValueError("Expected 0 or 1")
    return value


Binary = Annotated[Unit, AfterValidator(binary)]
Timestamp = Annotated[float, Field(strict=True, ge=0, le=253402300799)]
SessionId = Annotated[str, PathParam(pattern=SESSION_PATTERN)]
Scenario = Literal["LOW", "MEDIUM", "HIGH", "CRITICAL", "UNKNOWN"]

CONTEXT_FIELDS = {"is_night": (Binary, ...), "exercise_context": (Binary, ...),
                  "location_isolation_score": (Unit, ...)}
PROCESSED_FIELDS = {
    feature: (Bpm if feature == "heart_rate_bpm" else Unit, None)
    for features in MODALITY_FEATURES.values()
    for feature in features
}
AVAILABILITY_FIELDS = {f"{name}_available": (Binary, 0) for name in MODALITY_FEATURES}
Payload = create_model(
    "ProcessedFeatures", __config__=ConfigDict(extra="forbid"),
    **CONTEXT_FIELDS, **PROCESSED_FIELDS, **AVAILABILITY_FIELDS,
)


class SessionRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    session_id: str = Field(pattern=SESSION_PATTERN)
    timestamp: Timestamp | None = None


class RiskRequest(SessionRequest):
    features: Payload


class DemoRequest(SessionRequest):
    scenario: Scenario


class Sessions:
    def __init__(self, predictor):
        self.predictor = predictor
        self.engines = OrderedDict()
        self.lock = RLock()

    def require(self, session_id):
        try:
            return self.engines[session_id]
        except KeyError:
            raise HTTPException(404, "Unknown session") from None

    @staticmethod
    def timestamp(engine, requested):
        last = engine.last_timestamp
        if requested is None:
            now = time.time()
            return now if last is None or now > last else math.nextafter(last, math.inf)
        if last is not None and requested <= last:
            raise HTTPException(409, "Duplicate or out-of-order timestamp")
        return requested

    def update(self, observation, features, manual_sos=False):
        session_id = observation.session_id
        with self.lock:
            engine = self.engines.get(session_id)
            if engine is None:
                engine = ContinuousRiskEngine(self.predictor)
            try:
                result = engine.update(
                    features, self.timestamp(engine, observation.timestamp), manual_sos
                )
            except ValueError as error:
                raise HTTPException(422, str(error)) from None
            if session_id not in self.engines and len(self.engines) >= MAX_SESSIONS:
                oldest = next(
                    (key for key, value in self.engines.items() if not value.sos_latched), None
                )
                if oldest is None:
                    raise HTTPException(503, "Session capacity reached")
                del self.engines[oldest]
            self.engines[session_id] = engine
            self.engines.move_to_end(session_id)
            return {"session_id": session_id, **result}

    def acknowledge(self, observation):
        with self.lock:
            engine = self.require(observation.session_id)
            if not engine.sos_latched:
                raise HTTPException(409, "Session has no latched SOS")
            timestamp = self.timestamp(engine, observation.timestamp)
            acknowledged = engine.acknowledge_sos()
            engine.last_timestamp = timestamp
            event = engine.result(
                dict(raw_risk="UNKNOWN", risk_score=None, confidence=None,
                     probabilities={}, available_modalities=None),
                timestamp, "SOS_ACKNOWLEDGED",
            )
            self.engines.move_to_end(observation.session_id)
            return {"session_id": observation.session_id, **acknowledged, **event}


@asynccontextmanager
async def lifespan(app):
    app.state.sessions = Sessions(RiskPredictor(MODEL, SCHEMA))
    app.state.scenarios = json.loads(SCENARIOS.read_text(encoding="utf-8"))
    app.state.scenarios["UNKNOWN"] = dict.fromkeys(CONTEXT_FIELDS, 0)
    yield


app = FastAPI(title="RakshaChetna AI/ML", version="2.0", lifespan=lifespan)


@app.exception_handler(RequestValidationError)
async def validation_error(request: Request, error: RequestValidationError):
    return JSONResponse(
        status_code=422,
        content={"detail": [
            {key: issue[key] for key in ("loc", "msg", "type")}
            for issue in error.errors()
        ]},
    )


@app.get("/")
def root():
    return {"service": app.title, "version": app.version, "docs": "/docs", **SIMULATION}


@app.get("/health")
def health():
    return {"status": "ok", "model_loaded": True, **SIMULATION}


@app.post("/api/v2/risk")
def assess(observation: RiskRequest):
    return app.state.sessions.update(observation, observation.features.model_dump(exclude_none=True))


@app.post("/api/v2/sos")
def sos(observation: SessionRequest):
    return app.state.sessions.update(observation, {}, manual_sos=True)


@app.post("/api/v2/sos/acknowledge")
def acknowledge(observation: SessionRequest):
    return app.state.sessions.acknowledge(observation)


@app.get("/api/v2/status/{session_id}")
def status(session_id: SessionId):
    sessions = app.state.sessions
    with sessions.lock:
        engine = sessions.require(session_id)
        response = RESPONSE_CONFIG[engine.state]
        return {
            "session_id": session_id,
            "risk_level": engine.state,
            "last_timestamp": engine.last_timestamp,
            "sos_latched": engine.sos_latched,
            "action": response["action"],
            "next_interval_seconds": response["interval_seconds"],
            **SIMULATION,
        }


@app.get("/api/v2/history/{session_id}")
def history(session_id: SessionId):
    sessions = app.state.sessions
    with sessions.lock:
        return {"session_id": session_id, "history": list(sessions.require(session_id).history),
                **SIMULATION}


@app.get("/api/v2/demo/scenarios")
def demo_scenarios():
    return {"scenarios": list(app.state.scenarios), **SIMULATION}


@app.post("/api/v2/demo")
def demo(observation: DemoRequest):
    return app.state.sessions.update(observation, app.state.scenarios[observation.scenario])


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(app, host="127.0.0.1", port=8000)
