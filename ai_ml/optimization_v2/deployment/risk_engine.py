
import json
import math
import threading
from pathlib import Path
from collections import deque

import joblib
import numpy as np
import pandas as pd


RISK_LEVELS = ["LOW", "MEDIUM", "HIGH", "CRITICAL"]

RANK = {
    level: i for i, level in enumerate(RISK_LEVELS)
}

MODALITY_FEATURES = {
    "activity": [
        "activity_stationary_prob",
        "activity_dynamic_prob",
        "activity_transition_prob",
        "activity_lying_prob",
        "activity_rapid_posture_proxy",
        "activity_confidence"
    ],
    "voice": [
        "voice_fear_prob",
        "voice_anger_prob",
        "voice_sadness_prob",
        "voice_distress_proxy",
        "voice_calm_prob",
        "voice_positive_prob",
        "voice_confidence"
    ],
    "heart_rate": [
        "heart_rate_bpm"
    ],
    "stress": [
        "physio_stress_prob",
        "physio_baseline_prob",
        "physio_amusement_prob",
        "physio_confidence"
    ],
    "fall": [
        "fall_score"
    ]
}

RESPONSE_CONFIG = {
    "LOW": {
        "action": "PASSIVE_MONITORING",
        "interval_seconds": 10
    },
    "MEDIUM": {
        "action": "SAFETY_CHECK_IN",
        "interval_seconds": 5
    },
    "HIGH": {
        "action": "WARNING_AND_ALERT_PREPARATION",
        "interval_seconds": 2
    },
    "CRITICAL": {
        "action": "SOS_SIMULATION",
        "interval_seconds": 1
    },
    "UNKNOWN": {
        "action": "SENSOR_RECOVERY",
        "interval_seconds": 5
    }
}


class RiskPredictor:

    def __init__(self, model_path, schema_path):

        self.model = joblib.load(model_path)

        self.schema = json.loads(
            Path(schema_path).read_text()
        )

        self.features = self.schema["feature_names"]

        if list(self.model.feature_names_in_) != self.features:
            raise ValueError("Model/schema mismatch")

        self.classes = list(self.model.classes_)

        if set(self.classes) != set(RISK_LEVELS):
            raise ValueError("Unexpected model classes")

    @staticmethod
    def number(value, name, low, high):

        if isinstance(value, (str, bool)):
            raise ValueError(f"Invalid numeric value: {name}")

        value = float(value)

        if not math.isfinite(value):
            raise ValueError(f"Non-finite value: {name}")

        if not low <= value <= high:
            raise ValueError(f"Out-of-range value: {name}")

        return value

    def prepare_features(self, payload):

        if not isinstance(payload, dict):
            raise ValueError("Expected a dictionary")

        row = {}

        # Missing modality = explicit unavailability.
        for modality, features in MODALITY_FEATURES.items():

            flag = payload.get(
                f"{modality}_available", 0
            )

            if flag not in (0, 1):
                raise ValueError(
                    f"Invalid availability: {modality}"
                )

            available = int(flag)

            row[f"{modality}_available"] = available

            for feature in features:

                if not available:
                    row[feature] = 0.0
                    continue

                if feature not in payload:
                    raise ValueError(
                        f"Missing required feature: {feature}"
                    )

                low, high = (
                    (20, 250)
                    if feature == "heart_rate_bpm"
                    else (0, 1)
                )

                row[feature] = self.number(
                    payload[feature], feature, low, high
                )

        # Context must be explicitly supplied.
        for feature in [
            "is_night",
            "location_isolation_score",
            "exercise_context"
        ]:

            if feature not in payload:
                raise ValueError(
                    f"Missing context feature: {feature}"
                )

            row[feature] = self.number(
                payload[feature], feature, 0, 1
            )

        for name in ["is_night", "exercise_context"]:

            if row[name] not in (0, 1):
                raise ValueError(f"Expected binary context: {name}")

        # Recalculate interaction features internally.
        row["heart_rate_elevation_proxy"] = (
            float(np.clip(
                (row["heart_rate_bpm"] - 90) / 90,
                0, 1
            ))
            if row["heart_rate_available"]
            else 0.0
        )

        row["non_exercise_hr_elevation"] = (
            row["heart_rate_elevation_proxy"]
            * (1 - row["exercise_context"])
        )

        row["voice_physio_interaction"] = (
            row["voice_distress_proxy"]
            * row["physio_stress_prob"]
        )

        row["movement_voice_interaction"] = (
            row["activity_transition_prob"]
            * row["voice_distress_proxy"]
        )

        row["movement_physio_interaction"] = (
            row["activity_transition_prob"]
            * row["physio_stress_prob"]
        )

        row["context_distress_interaction"] = (
            row["location_isolation_score"]
            * row["voice_distress_proxy"]
        )

        row["fall_voice_interaction"] = (
            row["fall_score"]
            * row["voice_distress_proxy"]
        )

        row["fall_physio_interaction"] = (
            row["fall_score"]
            * row["physio_stress_prob"]
        )

        if set(row) != set(self.features):
            raise ValueError("Feature schema mismatch")

        return row

    def predict(self, payload):

        row = self.prepare_features(payload)

        available_count = sum(
            row[f"{m}_available"]
            for m in MODALITY_FEATURES
        )

        if available_count == 0:

            return {
                "raw_risk": "UNKNOWN",
                "risk_score": None,
                "confidence": None,
                "probabilities": {},
                "available_modalities": 0
            }

        X = pd.DataFrame(
            [row], columns=self.features
        )

        p = self.model.predict_proba(X)[0]

        probabilities = {
            c: float(v)
            for c, v in zip(self.classes, p)
        }

        raw_risk = max(
            probabilities,
            key=probabilities.get
        )

        # Ordinal model-derived score, not danger probability.
        score = sum(
            probabilities[level] * weight
            for level, weight in zip(
                RISK_LEVELS, [0, 33.33, 66.67, 100]
            )
        )

        return {
            "raw_risk": raw_risk,
            "risk_score": round(score, 2),
            "confidence": round(float(max(p)), 4),
            "probabilities": probabilities,
            "available_modalities": available_count
        }


class ContinuousRiskEngine:

    def __init__(
        self,
        predictor,
        alpha=0.65,
        escalation_count=2,
        deescalation_count=4,
        deescalation_seconds=15,
        max_gap_seconds=30,
        min_confidence=0.40
    ):

        self.predictor = predictor

        self.alpha = alpha
        self.escalation_count = escalation_count
        self.deescalation_count = deescalation_count
        self.deescalation_seconds = deescalation_seconds
        self.max_gap_seconds = max_gap_seconds
        self.min_confidence = min_confidence

        self.lock = threading.RLock()

        self.history = deque(maxlen=30)

        self.state = "UNKNOWN"
        self.sos_latched = False
        self.last_timestamp = None

        self.smoothed = None
        self.candidate = None
        self.candidate_count = 0
        self.candidate_since = None

    def clear_candidate(self):

        self.candidate = None
        self.candidate_count = 0
        self.candidate_since = None

    def acknowledge_sos(self):

        with self.lock:

            self.sos_latched = False

            # Acknowledgment does not imply safety.
            self.state = "HIGH"

            self.smoothed = None
            self.clear_candidate()

            return {
                "acknowledged": True,
                "risk_level": self.state,
                "sos_latched": False
            }

    def update(
        self,
        payload,
        timestamp,
        manual_sos=False
    ):

        with self.lock:

            timestamp = float(timestamp)

            if not math.isfinite(timestamp):
                raise ValueError("Invalid timestamp")

            if (
                self.last_timestamp is not None
                and timestamp <= self.last_timestamp
            ):
                raise ValueError(
                    "Duplicate or out-of-order observation"
                )

            if not isinstance(manual_sos, bool):
                raise ValueError("manual_sos must be boolean")

            # Manual SOS does not require sensor availability.
            if manual_sos:

                self.sos_latched = True
                self.state = "CRITICAL"
                self.last_timestamp = timestamp

                self.clear_candidate()

                return self.result(
                    {
                        "raw_risk": "UNKNOWN",
                        "risk_score": None,
                        "confidence": None,
                        "probabilities": {},
                        "available_modalities": None
                    },
                    timestamp,
                    "MANUAL_SOS"
                )

            # Validate and predict before changing state.
            prediction = self.predictor.predict(payload)

            gap = (
                self.last_timestamp is not None
                and timestamp - self.last_timestamp
                > self.max_gap_seconds
            )

            if gap:

                self.smoothed = None
                self.clear_candidate()

            self.last_timestamp = timestamp

            if self.sos_latched:

                self.state = "CRITICAL"

                return self.result(
                    prediction,
                    timestamp,
                    "SOS_LATCHED"
                )

            if prediction["raw_risk"] == "UNKNOWN":

                self.clear_candidate()
                self.smoothed = None

                # Sensor loss must not silently clear HIGH.
                if self.state not in ("HIGH", "CRITICAL"):
                    self.state = "UNKNOWN"

                return self.result(
                    prediction,
                    timestamp,
                    "INSUFFICIENT_SENSOR_DATA"
                )

            # Critical predictions trigger immediate simulation.
            if prediction["raw_risk"] == "CRITICAL":

                self.state = "CRITICAL"
                self.sos_latched = True

                self.clear_candidate()

                return self.result(
                    prediction,
                    timestamp,
                    "MODEL_CRITICAL"
                )

            p = np.array([
                prediction["probabilities"][level]
                for level in RISK_LEVELS
            ])

            if self.smoothed is None:

                self.smoothed = p

            else:

                self.smoothed = (
                    self.alpha * p
                    + (1 - self.alpha) * self.smoothed
                )

            proposed = RISK_LEVELS[
                int(self.smoothed.argmax())
            ]

            confidence = float(self.smoothed.max())

            if confidence < self.min_confidence:

                self.clear_candidate()

                if self.state not in ("HIGH", "CRITICAL"):
                    self.state = "UNKNOWN"

                return self.result(
                    prediction,
                    timestamp,
                    "LOW_MODEL_CONFIDENCE"
                )

            if self.state == "UNKNOWN":

                self.state = proposed
                self.clear_candidate()

            elif proposed == self.state:

                self.clear_candidate()

            else:

                if self.candidate != proposed:

                    self.candidate = proposed
                    self.candidate_count = 1
                    self.candidate_since = timestamp

                else:

                    self.candidate_count += 1

                upward = (
                    RANK[proposed] > RANK[self.state]
                )

                elapsed = (
                    timestamp - self.candidate_since
                )

                if (
                    upward
                    and self.candidate_count
                    >= self.escalation_count
                ):

                    self.state = proposed
                    self.clear_candidate()

                elif (
                    not upward
                    and self.candidate_count
                    >= self.deescalation_count
                    and elapsed >= self.deescalation_seconds
                ):

                    self.state = proposed
                    self.clear_candidate()

            if self.state == "CRITICAL":
                self.sos_latched = True

            return self.result(
                prediction,
                timestamp,
                "CONTINUOUS_ASSESSMENT"
            )

    def result(self, prediction, timestamp, reason):

        config = RESPONSE_CONFIG[self.state]

        result = {
            **prediction,
            "timestamp": timestamp,
            "risk_level": self.state,
            "action": config["action"],
            "next_interval_seconds":
                config["interval_seconds"],
            "sos_latched": self.sos_latched,
            "reason": reason,
            "simulation_only": True,
            "external_alert_sent": False
        }

        if self.smoothed is not None:

            result["smoothed_probabilities"] = {
                level: round(float(p), 4)
                for level, p in zip(
                    RISK_LEVELS, self.smoothed
                )
            }

        else:

            result["smoothed_probabilities"] = {}

        self.history.append(result.copy())

        return result
