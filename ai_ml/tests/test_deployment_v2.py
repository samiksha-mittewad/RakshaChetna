"""Integration and regression tests using the exported V2 Random Forest."""
import json
from collections import OrderedDict
from concurrent.futures import ThreadPoolExecutor
from unittest import TestCase
from unittest.mock import patch

from fastapi.testclient import TestClient

from ai_ml.optimization_v2.deployment.app import MODEL, SCHEMA, SCENARIOS, Payload, app
from ai_ml.optimization_v2.deployment.risk_engine import (
    MODALITY_FEATURES, RESPONSE_CONFIG, ContinuousRiskEngine, RiskPredictor,
)

SCENARIO_DATA = json.loads(SCENARIOS.read_text(encoding="utf-8"))
NO_SENSORS = {"is_night": 0, "location_isolation_score": 0, "exercise_context": 0}


class RiskEngineTests(TestCase):
    @classmethod
    def setUpClass(cls):
        cls.predictor = RiskPredictor(MODEL, SCHEMA)

    def setUp(self):
        self.engine = ContinuousRiskEngine(self.predictor)

    def update(self, level, timestamp):
        return self.engine.update(SCENARIO_DATA.get(level, NO_SENSORS), timestamp)

    def test_exported_scenarios_probabilities_order_and_repeatability(self):
        for level, payload in SCENARIO_DATA.items():
            with self.subTest(level=level):
                result = self.predictor.predict(payload)
                self.assertEqual(result["raw_risk"], level)
                reversed_payload = dict(reversed(list(payload.items())))
                self.assertEqual(self.predictor.prepare_features(reversed_payload),
                                 self.predictor.prepare_features(payload))
                for features in (reversed_payload, payload):
                    again = self.predictor.predict(features)
                    self.assertEqual(
                        {key: value for key, value in again.items() if key != "probabilities"},
                        {key: value for key, value in result.items() if key != "probabilities"},
                    )
                    for label, probability in result["probabilities"].items():
                        self.assertAlmostEqual(again["probabilities"][label], probability, places=14)
                self.assertEqual(list(result["probabilities"]), self.predictor.classes)
                self.assertAlmostEqual(sum(result["probabilities"].values()), 1)
                self.assertTrue(0 <= result["risk_score"] <= 100)
                self.assertAlmostEqual(result["confidence"], max(result["probabilities"].values()), places=4)

    def test_missing_modalities_are_zero_filled_and_derived_features_rebuilt(self):
        for name, features in MODALITY_FEATURES.items():
            with self.subTest(modality=name):
                payload = {**SCENARIO_DATA["LOW"], f"{name}_available": 0,
                           "voice_physio_interaction": 99}
                row = self.predictor.prepare_features(payload)
                self.assertTrue(all(row[feature] == 0 for feature in features))
                self.assertAlmostEqual(
                    row["voice_physio_interaction"], row["voice_distress_proxy"] * row["physio_stress_prob"]
                )
                self.assertEqual(self.predictor.predict(payload)["available_modalities"], 4)
        result = self.update("UNKNOWN", 1)
        self.assertEqual((result["raw_risk"], result["risk_level"]), ("UNKNOWN", "UNKNOWN"))
        self.assertEqual(result["available_modalities"], 0)
        self.assertIsNone(result["risk_score"])
        self.assertEqual(result["action"], "SENSOR_RECOVERY")

    def test_invalid_feature_inputs(self):
        for value in (float("nan"), float("inf"), -0.01, 1.01, "0.1", True):
            with self.subTest(value=value), self.assertRaises(ValueError):
                self.predictor.predict({**SCENARIO_DATA["LOW"], "voice_fear_prob": value})
        payload = dict(SCENARIO_DATA["LOW"])
        del payload["voice_fear_prob"]
        with self.assertRaisesRegex(ValueError, "Missing required feature"):
            self.predictor.predict(payload)
        with self.assertRaisesRegex(ValueError, "Missing context"):
            self.predictor.predict({})
        with self.assertRaisesRegex(ValueError, "Invalid availability"):
            self.predictor.predict({**NO_SENSORS, "voice_available": 2})

    def test_escalation_and_sensor_loss_during_high(self):
        expected = ("LOW", "LOW", "MEDIUM", "MEDIUM", "MEDIUM", "HIGH")
        observations = ("LOW", "MEDIUM", "MEDIUM", "HIGH", "HIGH", "HIGH")
        for time, (observation, state) in enumerate(zip(observations, expected)):
            result = self.update(observation, time * 5)
            self.assertEqual(result["risk_level"], state)
            self.assertEqual(result["action"], RESPONSE_CONFIG[state]["action"])
        result = self.update("UNKNOWN", 30)
        self.assertEqual((result["raw_risk"], result["risk_level"]), ("UNKNOWN", "HIGH"))
        self.assertEqual(result["reason"], "INSUFFICIENT_SENSOR_DATA")

    def test_immediate_critical_latch_acknowledgement_and_recovery(self):
        self.update("LOW", 0)
        critical = self.update("CRITICAL", 5)
        self.assertEqual(critical["reason"], "MODEL_CRITICAL")
        self.assertTrue(critical["sos_latched"])
        for name, time in (("LOW", 10), ("UNKNOWN", 15)):
            result = self.update(name, time)
            self.assertEqual(result["risk_level"], "CRITICAL")
            self.assertEqual(result["reason"], "SOS_LATCHED")
        self.assertEqual(self.engine.acknowledge_sos()["risk_level"], "HIGH")
        for time in (20, 21, 22, 23):
            self.assertEqual(self.update("LOW", time)["risk_level"], "HIGH")
        self.assertEqual(self.update("LOW", 35)["risk_level"], "LOW")

    def test_manual_sos_timestamp_validation_and_independence(self):
        result = self.engine.update({}, 8, manual_sos=True)
        self.assertEqual((result["reason"], result["risk_level"]), ("MANUAL_SOS", "CRITICAL"))
        self.assertTrue(result["sos_latched"])
        self.assertFalse(result["external_alert_sent"])
        for timestamp in (8, 7, float("nan"), float("inf")):
            with self.subTest(timestamp=timestamp), self.assertRaises(ValueError):
                self.update("LOW", timestamp)
        independent = ContinuousRiskEngine(self.predictor)
        self.assertEqual(independent.update(SCENARIO_DATA["LOW"], 8)["risk_level"], "LOW")
        self.assertEqual(len(self.engine.history), 1)


class APITests(TestCase):
    @classmethod
    def setUpClass(cls):
        cls.client = cls.enterClassContext(TestClient(app))

    def demo(self, session_id, scenario, timestamp=None):
        return self.client.post("/api/v2/demo", json={
            "session_id": session_id, "scenario": scenario, "timestamp": timestamp,
        })

    def test_health_documentation_and_openapi(self):
        for path in ("/", "/health", "/docs", "/openapi.json"):
            with self.subTest(path=path):
                self.assertEqual(self.client.get(path).status_code, 200)
        self.assertTrue(self.client.get("/health").json()["model_loaded"])
        paths = self.client.get("/openapi.json").json()["paths"]
        self.assertIn("/api/v2/risk", paths)
        self.assertIn("/api/v2/sos/acknowledge", paths)

    def test_risk_processed_payload_and_json_serialization(self):
        payload = {key: value for key, value in SCENARIO_DATA["LOW"].items() if key in Payload.model_fields}
        response = self.client.post("/api/v2/risk", json={"session_id": "risk-good", "features": payload})
        self.assertEqual(response.status_code, 200, response.text)
        self.assertEqual(response.headers["content-type"], "application/json")
        result = response.json()
        self.assertEqual(result["risk_level"], "LOW")
        self.assertEqual(result["available_modalities"], 5)
        self.assertTrue(result["simulation_only"])
        self.assertFalse(result["external_alert_sent"])
        self.assertIsInstance(result["timestamp"], float)
        self.assertAlmostEqual(sum(result["probabilities"].values()), 1)

    def test_risk_validation_and_no_invalid_session_allocation(self):
        for features in ({}, {**NO_SENSORS, "voice_available": 1},
                         {**NO_SENSORS, "location_isolation_score": 2},
                         {**NO_SENSORS, "raw_audio": "demo"},
                         {**NO_SENSORS, "voice_available": True}):
            with self.subTest(features=features):
                reply = self.client.post("/api/v2/risk", json={"session_id": "risk-bad", "features": features})
                self.assertEqual(reply.status_code, 422, reply.text)
        self.assertEqual(self.client.get("/api/v2/status/risk-bad").status_code, 404)
        reply = self.client.post(
            "/api/v2/risk",
            content='{"session_id":"risk-bad","features":{"is_night":0,"exercise_context":0,'
                    '"location_isolation_score":NaN}}',
            headers={"Content-Type": "application/json"},
        )
        self.assertEqual(reply.status_code, 422)

    def test_all_demo_scenarios_and_missing_sensors(self):
        scenarios = self.client.get("/api/v2/demo/scenarios").json()["scenarios"]
        self.assertEqual(set(scenarios), {*SCENARIO_DATA, "UNKNOWN"})
        for scenario in scenarios:
            with self.subTest(scenario=scenario):
                reply = self.demo(f"all-{scenario}", scenario, 1)
                self.assertEqual(reply.status_code, 200, reply.text)
                result = reply.json()
                self.assertEqual(result["raw_risk"], scenario)
                self.assertEqual(result["risk_level"], scenario)
                self.assertEqual(result["sos_latched"], scenario == "CRITICAL")
                if scenario == "UNKNOWN":
                    self.assertIsNone(result["confidence"])
                    self.assertEqual(result["probabilities"], {})

    def test_escalation_and_independent_sessions(self):
        for time, observation, expected in (
            (1, "LOW", "LOW"), (6, "MEDIUM", "LOW"), (11, "MEDIUM", "MEDIUM"),
            (16, "HIGH", "MEDIUM"), (21, "HIGH", "MEDIUM"), (26, "HIGH", "HIGH"),
            (31, "UNKNOWN", "HIGH"), (36, "CRITICAL", "CRITICAL"), (41, "LOW", "CRITICAL"),
        ):
            self.assertEqual(self.demo("escalate", observation, time).json()["risk_level"], expected)
        self.assertEqual(self.demo("independent", "LOW", 1).json()["risk_level"], "LOW")

    def test_sos_acknowledgement_status_and_history(self):
        session_id = "manual-sos"
        sos = self.client.post("/api/v2/sos", json={"session_id": session_id, "timestamp": 5})
        self.assertEqual(sos.status_code, 200)
        self.assertEqual(sos.json()["reason"], "MANUAL_SOS")
        self.assertTrue(sos.json()["sos_latched"])
        self.assertFalse(sos.json()["external_alert_sent"])
        self.assertTrue(self.client.get(f"/api/v2/status/{session_id}").json()["sos_latched"])
        endpoint = "/api/v2/sos/acknowledge"
        self.assertEqual(self.client.post(endpoint, json={"session_id": session_id, "timestamp": 5}).status_code, 409)
        ack = self.client.post(endpoint, json={"session_id": session_id, "timestamp": 6})
        self.assertEqual(ack.status_code, 200)
        self.assertEqual(ack.json()["risk_level"], "HIGH")
        self.assertFalse(ack.json()["sos_latched"])
        self.assertEqual(self.client.post(endpoint, json={"session_id": session_id}).status_code, 409)
        history = self.client.get(f"/api/v2/history/{session_id}").json()["history"]
        self.assertEqual([event["reason"] for event in history], ["MANUAL_SOS", "SOS_ACKNOWLEDGED"])
        self.assertEqual([event["timestamp"] for event in history], [5, 6])

    def test_session_ids_and_unknown_sessions(self):
        self.assertEqual(self.demo("bad session", "LOW", 1).status_code, 422)
        self.assertEqual(self.client.get("/api/v2/status/bad.session").status_code, 422)
        for route in ("status", "history"):
            self.assertEqual(self.client.get(f"/api/v2/{route}/never-seen").status_code, 404)
        self.assertEqual(self.client.post("/api/v2/sos/acknowledge", json={"session_id": "never-seen"}).status_code, 404)

    def test_timestamp_order_and_thread_safety(self):
        with ThreadPoolExecutor(max_workers=4) as executor:
            results = list(executor.map(lambda _: self.demo("concurrent", "LOW", 30), range(4)))
        self.assertEqual(sorted(reply.status_code for reply in results), [200, 409, 409, 409])
        self.assertEqual(self.demo("concurrent", "LOW", 29).status_code, 409)
        self.assertEqual(self.demo("concurrent", "LOW", -1).status_code, 422)
        self.assertEqual(self.demo("concurrent", "LOW").status_code, 200)
        history = self.client.get("/api/v2/history/concurrent").json()["history"]
        self.assertEqual(len(history), 2)
        self.assertGreater(history[-1]["timestamp"], history[0]["timestamp"])

    def test_session_capacity_and_history_bound(self):
        isolated = self.client
        with (patch.object(app.state.sessions, "engines", OrderedDict()),
              patch("ai_ml.optimization_v2.deployment.app.MAX_SESSIONS", 2)):
            for time in range(32):
                self.assertEqual(isolated.post("/api/v2/sos", json={
                    "session_id": "retain-latch", "timestamp": time,
                }).status_code, 200)
            history = isolated.get("/api/v2/history/retain-latch").json()["history"]
            self.assertEqual(len(history), 30)
            self.assertEqual(history[0]["timestamp"], 2)
            for session in ("evictable", "new"):
                self.assertEqual(isolated.post("/api/v2/demo", json={
                    "session_id": session, "scenario": "LOW",
                }).status_code, 200)
            self.assertEqual(isolated.get("/api/v2/status/evictable").status_code, 404)
            self.assertEqual(isolated.get("/api/v2/status/retain-latch").status_code, 200)
            self.assertEqual(isolated.post("/api/v2/sos", json={"session_id": "new"}).status_code, 200)
            self.assertEqual(isolated.post("/api/v2/sos", json={"session_id": "overflow"}).status_code, 503)
