"""Verify the V2 export and exercise the six frozen models on CPU."""
import argparse
import hashlib
import json
from pathlib import Path

import joblib
import numpy as np
import pandas as pd
import xgboost as xgb
from scipy.special import softmax

from ai_ml.optimization_v2.deployment.app import MODEL, SCHEMA, SCENARIOS
from ai_ml.optimization_v2.deployment.risk_engine import RiskPredictor

EXPORT = MODEL.parent.parent
MODELS = MODEL.parent
EXPORTED_METRICS = (
    "activity_final_evaluation/activity_v2_overall_metrics.csv",
    "voice_calibration/voice_calibrated_metrics.csv",
    "voice_final_evaluation/voice_v2_overall_metrics.csv",
    "voice_final_evaluation/voice_v2_emotion_proxy_metrics.json",
    "heart_rate_final_evaluation/heart_v2_final_metrics.csv",
    "stress_final_evaluation/stress_binary_metrics.csv",
    "fall_final_evaluation/fall_final_metrics.json",
    "risk_final/risk_final_metrics_v2.json",
)
RUNTIME_FILES = {
    *(f"models/{name}_model_metadata_v2.json"
      for name in ("activity", "voice", "heart_rate", "stress", "fall", "risk")),
    "models/activity_recognition_model_v2.ubj", "models/activity_label_encoder_v2.joblib",
    "models/voice_emotion_model_v2.joblib", "models/voice_label_encoder_v2.joblib",
    "models/heart_rate_estimation_model_v2.ubj", "models/physiological_stress_model_v2.ubj",
    "models/stress_isotonic_calibrator_v2.joblib", "models/fall_detection_model_v2.joblib",
    "models/rakshachetna_risk_model_v2.joblib", "deployment/risk_engine.py",
    "deployment/final_fusion_schema_v2.json", "deployment/demo_scenarios.json",
    "config/heart_rate_inference_schema_v2.json", "config/stress_inference_schema_v2.json",
    *(f"evaluation/{name}" for name in EXPORTED_METRICS),
}


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8"))


def require(condition, message):
    if not condition:
        raise ValueError(message)


def verify_export(full):
    entries = {entry["path"]: entry for entry in read_json(EXPORT / "export_manifest.json")}
    require(len(entries) == 477, "Expected 477 unique export manifest entries")
    require(RUNTIME_FILES <= entries.keys(), "Runtime files missing from manifest")
    failures = []
    paths = entries.keys() if full else RUNTIME_FILES
    for name in sorted(paths):
        entry = entries[name]
        path = (EXPORT / name).resolve()
        if not path.is_relative_to(EXPORT) or not path.is_file():
            failures.append(f"Missing or invalid path: {name}")
            continue
        with path.open("rb") as stream:
            digest = hashlib.file_digest(stream, "sha256").hexdigest()
        if path.stat().st_size != entry["size_bytes"] or digest != entry["sha256"]:
            failures.append(f"Size or SHA-256 mismatch: {name}")
    return {"checked": len(paths), "mode": "full" if full else "runtime", "failures": failures}


def metadata(name):
    return read_json(MODELS / f"{name}_model_metadata_v2.json")


def booster(filename, meta):
    model = xgb.Booster()
    model.load_model(MODELS / filename)
    model.set_param({"device": "cpu", "nthread": 1})
    require(model.num_features() == meta["feature_count"] == len(meta["feature_names"]),
            "XGBoost feature count mismatch")
    if model.feature_names is not None:
        require(model.feature_names == meta["feature_names"], "XGBoost feature order mismatch")
    config = json.loads(model.save_config())["learner"]
    require(config["generic_param"]["device"] == "cpu", "Expected CPU predictor")
    return model, int(config["learner_model_param"]["num_class"])


def fixture(meta, **values):
    # Generated numeric input for a wiring check, never an evaluation sample.
    return pd.DataFrame([{name: values.get(name, 0.0) for name in meta["feature_names"]}])


def check_probabilities(p, count):
    require(p.shape == (1, count) and np.isfinite(p).all()
            and (p >= 0).all() and (p <= 1).all() and np.allclose(p.sum(axis=1), 1),
            "Invalid probability vector")


def activity():
    meta = metadata("activity")
    model, count = booster(meta["model_filename"], meta)
    encoder = joblib.load(MODELS / meta["label_encoder_filename"])
    require(list(encoder.classes_) == meta["classes"] and count == len(meta["classes"]),
            "Activity class mapping mismatch")
    logits = model.predict(xgb.DMatrix(fixture(meta)), output_margin=True)
    p = softmax(logits / meta["temperature"], axis=1)
    check_probabilities(p, count)
    return {"features": meta["feature_count"], "predicted_class": str(encoder.classes_[p.argmax()])}


def voice():
    meta = metadata("voice")
    model = joblib.load(MODELS / "voice_emotion_model_v2.joblib")
    encoder = joblib.load(MODELS / "voice_label_encoder_v2.joblib")
    require(model.n_features_in_ == meta["handcrafted_features"] + meta["deep_features"]
            == len(meta["feature_names"]) == meta["feature_count"], "Voice feature count mismatch")
    require(list(model.classes_) == meta["encoded_classes"]
            and list(encoder.classes_) == meta["classes"], "Voice class mapping mismatch")
    p = model.predict_proba(fixture(meta).to_numpy())
    check_probabilities(p, len(meta["classes"]))
    return {"features": model.n_features_in_, "predicted_class": str(encoder.classes_[p.argmax()])}


def heart_rate():
    meta = metadata("heart_rate")
    schema = read_json(EXPORT / "config/heart_rate_inference_schema_v2.json")
    baseline = schema["baseline_feature"]
    require(schema["feature_names"] == meta["feature_names"] and baseline in meta["feature_names"]
            and schema["prediction_formula"] == meta["prediction_formula"]
            == "spectral_hr_bpm + predicted_residual", "Heart rate schema mismatch")
    model, count = booster(meta["model_file"], meta)
    require(count == 0, "Expected heart rate regression")
    features = fixture(meta, **{baseline: 75.0})
    residual = float(model.predict(xgb.DMatrix(features))[0])
    bpm = float(features[baseline].iloc[0]) + residual
    require(np.isfinite(bpm) and not schema["prediction_clipping"], "Invalid heart rate output")
    return {"features": meta["feature_count"], "spectral_bpm": 75.0, "residual": residual, "bpm": bpm}


def stress():
    meta = metadata("stress")
    schema = read_json(EXPORT / "config/stress_inference_schema_v2.json")
    model, count = booster("physiological_stress_model_v2.ubj", meta)
    encoding = schema["class_encoding"]
    require(schema["feature_names"] == meta["feature_names"]
            and encoding == {"amusement": 0, "baseline": 1, "stress": 2}
            and count == len(encoding), "Stress schema mismatch")
    calibrator = joblib.load(MODELS / "stress_isotonic_calibrator_v2.joblib")
    p = model.predict(xgb.DMatrix(fixture(meta)))
    check_probabilities(p, count)
    calibrated = float(calibrator.predict(p[:, encoding["stress"]])[0])
    require(0 <= calibrated <= 1, "Invalid calibrated stress probability")
    return {"features": meta["feature_count"], "calibrated_stress_prob": calibrated}


def fall():
    meta = metadata("fall")
    model = joblib.load(MODELS / "fall_detection_model_v2.joblib")
    indices = meta["feature_indices"]
    original = meta["original_features"]
    require(model.n_features_in_ == len(set(indices)) == len(meta["feature_names"])
            == meta["feature_count"] and min(indices) >= 0
            and max(indices) < len(original), "Fall feature selection mismatch")
    require([original[index] for index in indices] == meta["feature_names"],
            "Fall feature order mismatch")
    require(list(model.classes_) == [0, 1], "Fall class mapping mismatch")
    p = model.predict_proba(np.zeros((1, len(original)))[:, indices])
    check_probabilities(p, 2)
    return {"features": model.n_features_in_, "fall_score": float(p[0, 1]),
            "recording_threshold": meta["decision_threshold"]}


def risk():
    meta = metadata("risk")
    predictor = RiskPredictor(MODEL, SCHEMA)
    require(predictor.features == meta["feature_names"]
            and predictor.model.n_features_in_ == len(predictor.features) == meta["feature_count"]
            and predictor.classes == meta["model_classes"]
            and predictor.model.n_estimators == 300, "Risk model metadata mismatch")
    observed = {}
    for expected, features in read_json(SCENARIOS).items():
        result = predictor.predict(features)
        require(result["raw_risk"] == expected, f"Risk scenario {expected} disagreed with model")
        check_probabilities(np.array([list(result["probabilities"].values())]), 4)
        observed[expected] = result
    return {"features": meta["feature_count"], "scenario_predictions": observed}


def verify(full=True):
    integrity = verify_export(full)
    report = {"integrity": integrity, "models": {}}
    for check in (activity, voice, heart_rate, stress, fall, risk):
        try:
            require(not integrity["failures"], "Artifact integrity check failed")
            report["models"][check.__name__] = {
                "passed": True,
                "input": "exported fusion scenarios" if check is risk else "synthetic feature smoke test",
                **check(),
            }
        except Exception as error:
            report["models"][check.__name__] = {"passed": False, "error": str(error)}
    report["passed"] = all(model["passed"] for model in report["models"].values())
    return report


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", action="store_true", help="Verify the shipped runtime subset")
    parser.add_argument("--report", type=Path, help="Optional JSON output path")
    args = parser.parse_args()
    report = verify(full=not args.runtime)
    output = json.dumps(report, indent=2, allow_nan=False)
    if args.report:
        args.report.write_text(output + "\n", encoding="utf-8")
    print(output)
    raise SystemExit(0 if report["passed"] else 1)
