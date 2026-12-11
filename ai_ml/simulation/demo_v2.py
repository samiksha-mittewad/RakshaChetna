"""Replay exported V2 fusion observations through the local simulation."""
import json
from datetime import datetime, timedelta, timezone

from ai_ml.optimization_v2.deployment.app import MODEL, SCHEMA, SCENARIOS, SessionRequest, Sessions
from ai_ml.optimization_v2.deployment.risk_engine import MODALITY_FEATURES, RiskPredictor


def run():
    scenarios = json.loads(SCENARIOS.read_text(encoding="utf-8"))
    sessions = Sessions(RiskPredictor(MODEL, SCHEMA))
    start = datetime(2026, 1, 1, tzinfo=timezone.utc)
    sequence = ["LOW"] + ["MEDIUM"] * 3 + ["HIGH"] * 4 + ["CRITICAL", "LOW", "ACK"] + ["LOW"] * 4

    print("RakshaChetna V2 | SOS simulation only | UTC scenario replay")
    for index, scenario in enumerate(sequence):
        timestamp = start + timedelta(seconds=5 * index)
        request = SessionRequest(session_id="academic-demo", timestamp=timestamp.timestamp())
        if scenario == "ACK":
            result = sessions.acknowledge(request)
            available = "-"
        else:
            features = scenarios[scenario]
            result = sessions.update(request, features)
            available = ",".join(name for name in MODALITY_FEATURES if features.get(f"{name}_available"))
        print(
            f"{timestamp:%H:%M:%S}Z {scenario:8} | sensors={available} "
            f"| raw={result['raw_risk']} | state={result['risk_level']} "
            f"| score={result['risk_score']} | confidence={result['confidence']} "
            f"| {result['action']} ({result['next_interval_seconds']}s) "
            f"| SOS={'latched' if result['sos_latched'] else 'clear'} | {result['reason']}"
        )


if __name__ == "__main__":
    run()
