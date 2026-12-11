# RakshaChetna AI/ML V2

RakshaChetna is a research prototype for context-aware safety monitoring. The local FastAPI service combines processed activity, voice, heart-rate, physiological-stress and fall features with context. A frozen Random Forest estimates synthetic scenario risk, and a per-session state machine decides which monitoring response to simulate. SOS responses are local simulations.

## Run locally

Use the `ai-ml` worktree and Python 3.12. The repository tracks deployment code, the export manifest, schemas, demo inputs and aggregate metrics. The trained binaries are distributed separately. See the [exact list of ignored V2 model files](ignored-v2-models.md).

### Install the inference artifacts

Obtain the trusted `rakshachetna-inference-v2.zip` (26,778,778 bytes) and save it in Downloads. The archive contains six trained models, two label encoders, one calibrator, six metadata files, three schemas and the demo scenarios. It includes one copy of the forest, under `models/`, and a `SHA256SUMS.txt` manifest for the 19 files. The companion `rakshachetna-inference-v2.zip.sha256` lists the archive digest. For the full historical export, keep the original Colab directory structure under `ai_ml/optimization_v2/`.

From the root of a fresh `ai-ml` checkout, run in PowerShell. The copy step preserves existing files that match the release.

```powershell
$zip = Join-Path $env:USERPROFILE 'Downloads/rakshachetna-inference-v2.zip'
$expected = '6e24ba6b47ef512433e507a9acff2dc5291740c619a5d3cc0cf9856f6932aea8'
if ((Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash -ne $expected) {
    throw 'Inference ZIP SHA-256 mismatch'
}

$stage = Join-Path ([System.IO.Path]::GetTempPath()) ('rakshachetna-' + [guid]::NewGuid())
$target = (Resolve-Path -LiteralPath 'ai_ml/optimization_v2').Path
Expand-Archive -LiteralPath $zip -DestinationPath $stage -ErrorAction Stop

$members = foreach ($line in Get-Content -LiteralPath (Join-Path $stage 'SHA256SUMS.txt')) {
    $digest, $relative = $line -split '  ', 2
    $source = Join-Path $stage $relative
    $destination = Join-Path $target $relative
    if ((Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash -ne $digest) {
        throw "Archive member SHA-256 mismatch: $relative"
    }
    if ((Test-Path -LiteralPath $destination) -and
        (Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash -ne $digest) {
        throw "Existing file differs from the release: $relative"
    }
    [pscustomobject]@{ Source = $source; Destination = $destination }
}
foreach ($member in $members) {
    if (-not (Test-Path -LiteralPath $member.Destination)) {
        New-Item -ItemType Directory -Path (Split-Path -Parent $member.Destination) -Force | Out-Null
        Copy-Item -LiteralPath $member.Source -Destination $member.Destination -ErrorAction Stop
    }
}
```

The deployed forest should now be at `ai_ml/optimization_v2/models/rakshachetna_risk_model_v2.joblib`. Use only model files from a trusted project release. For distribution, attach the ZIP and its `.sha256` sidecar to a versioned GitHub Release that points to the approved `ai-ml` revision. This keeps model binaries out of Git history and gives teammates a versioned download. [GitHub Release asset documentation](https://docs.github.com/en/repositories/releasing-projects-on-github/managing-releases-in-a-repository)

### Verify, replay and start the API

Run from the checkout root, such as `C:\RakshaChetna-ML`. On a new machine, create `.venv` once with `py -3.12 -m venv .venv`. Skip installation when the pinned packages are already installed.

```powershell
.\.venv\Scripts\python.exe -m pip install -r ai_ml/requirements-inference.txt
.\.venv\Scripts\python.exe -m ai_ml.tests.verify_models --runtime
.\.venv\Scripts\python.exe -m ai_ml.tests.run_deployment_checks --runtime --report (Join-Path $env:TEMP 'rakshachetna-v2-runtime-verification.json')
.\.venv\Scripts\python.exe -m ai_ml.simulation.demo_v2
.\.venv\Scripts\python.exe -m ai_ml.optimization_v2.deployment.app
```

The training environment remains in `requirements.txt` and `requirements-lock.txt`. If you have the full Colab export, omit `--runtime` to verify the size and SHA-256 of all 477 manifest entries before deserializing models. The release ZIP plus the checkout supports the runtime checks.

The service binds to `http://127.0.0.1:8000`. Open `http://127.0.0.1:8000/docs` to run requests in Swagger. For a browser demo, call `POST /api/v2/demo` with a fresh session ID and use the same ID across observations. Start with LOW, send MEDIUM three times and HIGH four times, then send CRITICAL and LOW. Acknowledge the SOS and send four LOW observations spaced five seconds apart. Supply ascending timestamps five seconds apart for a replay without waiting. The CLI runs this sequence with exported observations and prints raw prediction, continuous state, score, confidence, modalities, action, interval and latch status.

## Architecture and datasets

```text
Sensor windows -> training-compatible feature extraction -> modality models
    -> processed modality features + context + availability flags
    -> 35 ordered fusion features -> Random Forest -> continuous risk engine
    -> local FastAPI responses and simulated SOS
```

| Modality and dataset | Preprocessing and model |
| --- | --- |
| Activity · HAPT/UCI HAR | Accelerometer and gyroscope windows at 50 Hz, 128 samples with a 64-sample stride. The 116 engineered features feed a 12-class XGBoost model. Temperature scaling uses exported logits and the fitted temperature. |
| Voice · RAVDESS | 16 kHz clips with 237 handcrafted audio features and 1,536 frozen Wav2Vec2 embedding features. A sigmoid-calibrated linear SVM predicts eight acted emotion classes. |
| Heart rate · PPG-DaLiA | Wearable-derived spectral and motion features from eight-second windows with a two-second stride. XGBoost predicts a residual from 40 features. Add the residual to `spectral_hr_bpm` to get the estimate in BPM, following the exported schema. |
| Stress · WESAD | 68 physiological and motion features from 60-second windows with a 30-second stride. Multiclass XGBoost maps amusement, baseline and stress to indices 0, 1 and 2. Isotonic calibration applies to the stress column for fusion. |
| Fall · SisFall | 200 Hz accelerometer windows of three seconds with a half-second stride. The ExtraTrees model uses 242 selected features from 244. Evaluation aggregates a recording's maximum window score with a threshold near 0.16. The window score has no calibrated real-world fall probability interpretation. |

Participant- or actor-level splits were used in the modality evaluations. Fusion used out-of-fold modality scores to reduce leakage and independently sampled those predictions into synthetic context scenarios. The fusion dataset contains 23,992 rows and 35 features. The 300-tree Random Forest predicts LOW, MEDIUM, HIGH and CRITICAL. Its four-class distribution produces an ordinal 0–100 score. The predictor zero-fills unavailable modality features, rebuilds interaction features and uses the exact order in the deployment schema. When all modalities are unavailable it returns UNKNOWN with null score and confidence.

The engine smooths probabilities with an exponential moving average, applies escalation and de-escalation persistence, resets smoothing after long gaps and preserves HIGH during sensor loss. A CRITICAL prediction or manual SOS latches CRITICAL immediately. Acknowledgement moves the state to HIGH. Sustained lower-risk observations are required for recovery.

| Continuous state | Simulated response | Next observation |
| --- | --- | --- |
| LOW | `PASSIVE_MONITORING` | 10 s |
| MEDIUM | `SAFETY_CHECK_IN` | 5 s |
| HIGH | `WARNING_AND_ALERT_PREPARATION` | 2 s |
| CRITICAL | `SOS_SIMULATION` | 1 s |
| UNKNOWN | `SENSOR_RECOVERY` | 5 s |

## Exported evaluation

These figures are from the Colab evaluation artifacts. Local verification executes the frozen models and API. The export contains no complete held-out modality feature vectors for the five upstream models, so their local inference checks use synthetic feature vectors. The local forest checks use the exported fusion scenarios.

| Model and evaluation scope | Verified metrics | Exported source under `evaluation/` |
| --- | --- | --- |
| Activity, participant-independent test | 86.52% accuracy, 76.02% macro F1 | `activity_final_evaluation/activity_v2_overall_metrics.csv` |
| Voice, actor-independent test, calibrated model | 48.00% accuracy, 48.01% macro F1, 85.83% distress-proxy recall, 80.52% distress-proxy ROC-AUC | `voice_calibration/voice_calibrated_metrics.csv` |
| Heart rate, participant-independent test | 8.8632 BPM MAE, 14.1598 BPM RMSE, 0.6436 R² | `heart_rate_final_evaluation/heart_v2_final_metrics.csv` |
| Stress, calibrated binary test | 98.36% recall, 97.16% specificity, 96.00% F1, 99.77% ROC-AUC | `stress_final_evaluation/stress_binary_metrics.csv` |
| Fall, recording-level staged test | 97.83% accuracy, 99.73% sensitivity, 96.41% specificity, 97.52% F1, 99.96% ROC-AUC | `fall_final_evaluation/fall_final_metrics.json` |
| Risk, synthetic validation and test | Validation 73.69% accuracy and 73.87% macro F1. Test 72.31% accuracy, 72.27% macro F1, 86.48% CRITICAL recall and 92.45% combined HIGH/CRITICAL recall. | `risk_final/risk_final_metrics_v2.json` |

The export also includes a separate voice final-evaluation summary with 48.69% macro F1 and a hard-label emotion-proxy summary with 88.33% recall. The voice row above uses one calibrated evaluation for both the classification and probability-based proxy metrics.

## API contract

| Endpoint | Input and result |
| --- | --- |
| `GET /` | Service metadata and docs link |
| `GET /health` | Ready status after the forest and schema load |
| `POST /api/v2/risk` | `session_id`, optional `timestamp` and a `features` object. Returns the observation and continuous assessment. |
| `POST /api/v2/sos` | `session_id` and optional `timestamp`. Latches CRITICAL without a sensor observation. |
| `POST /api/v2/sos/acknowledge` | `session_id` and optional `timestamp`. Records acknowledgement and moves a latched session to HIGH. |
| `GET /api/v2/status/{session_id}` | Current continuous state, action, interval, latch and most recent timestamp |
| `GET /api/v2/history/{session_id}` | Up to 30 observations and acknowledgement events, oldest first |
| `GET /api/v2/demo/scenarios` | Names of supported demo inputs |
| `POST /api/v2/demo` | `session_id`, optional `timestamp` and `scenario`. Replays an exported input or a generated no-sensor observation for UNKNOWN. |

Supply these context fields for every risk observation: `is_night` and `exercise_context` are numeric 0 or 1. `location_isolation_score` is in [0, 1]. Each modality has a numeric 0 or 1 availability flag, defaulting to 0. Set the flag to 1 only when the upstream observation passes the application's quality and freshness checks. Supply all listed features for an available modality. A modality's features return to zero inside the predictor when it is unavailable. The service calculates the eight derived features internally.

| Availability flag | Required processed features when available |
| --- | --- |
| `activity_available` | `activity_stationary_prob`, `activity_dynamic_prob`, `activity_transition_prob`, `activity_lying_prob`, `activity_rapid_posture_proxy`, `activity_confidence` |
| `voice_available` | `voice_fear_prob`, `voice_anger_prob`, `voice_sadness_prob`, `voice_distress_proxy`, `voice_calm_prob`, `voice_positive_prob`, `voice_confidence` |
| `heart_rate_available` | `heart_rate_bpm` in [20, 250] |
| `stress_available` | `physio_stress_prob` (calibrated), `physio_baseline_prob`, `physio_amusement_prob`, `physio_confidence`. Raw class diagnostics and calibrated stress values need not sum to one. |
| `fall_available` | `fall_score` |

Other listed scores must be finite numbers in [0, 1]. Use JSON numbers for flags and scores. The API accepts processed model outputs and context. Upstream components are responsible for feature extraction and determining availability.

A no-sensor observation and its response:

```json
{
  "session_id": "class-demo",
  "timestamp": 1767225600,
  "features": {
    "is_night": 0,
    "location_isolation_score": 0.1,
    "exercise_context": 0
  }
}
```

```json
{
  "session_id": "class-demo",
  "timestamp": 1767225600.0,
  "raw_risk": "UNKNOWN",
  "risk_level": "UNKNOWN",
  "risk_score": null,
  "confidence": null,
  "probabilities": {},
  "smoothed_probabilities": {},
  "available_modalities": 0,
  "action": "SENSOR_RECOVERY",
  "next_interval_seconds": 5,
  "sos_latched": false,
  "reason": "INSUFFICIENT_SENSOR_DATA",
  "simulation_only": true,
  "external_alert_sent": false
}
```

Send an exported demo observation from PowerShell:

```powershell
Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8000/api/v2/demo `
  -ContentType application/json -Body '{"session_id":"class-demo","scenario":"LOW"}'
```

Use one session ID per monitoring session. IDs contain 1–64 ASCII letters, digits, underscores or hyphens. Timestamps are Unix seconds and must increase strictly per session. When omitted, the service supplies an increasing timestamp. The server stores up to 128 sessions in memory. At capacity it evicts the least recently updated unlatched session. It returns 503 if every session is latched. A restart clears state. Run one worker so requests share the same in-memory session store.

A 422 indicates malformed input or missing features, 404 indicates an unknown session, and 409 indicates a duplicate or out-of-order timestamp or an acknowledgement without a latch. Clients should inspect `detail` on errors and use `next_interval_seconds` to schedule the next observation. For a local integration, the existing backend can relay JSON to the loopback API and return the assessment to Android. A device's loopback address identifies the device itself. The current repository changes cover the AI/ML service. The application backend and Android client still require integration.

## Colab notebook

Place the downloaded notebook at `C:\RakshaChetna-ML\ai_ml\notebooks\RakshaChetna_V2.ipynb`. Review credentials and cell outputs before committing a copy.

## Project layout and limitations

- `optimization_v2/config/` contains feature-level inference schemas. `optimization_v2/models/` contains metadata and receives trusted model binaries from the export.
- `optimization_v2/deployment/` contains the exported continuous risk engine, fusion schema, scenarios and FastAPI entry point.
- `optimization_v2/evaluation/` contains aggregate evaluation evidence. `evaluation/local_verification_v2.json` records local verification results.
- `tests/` holds verifiers and regression tests. `simulation/` holds the CLI replay. The existing source and notebooks directories remain available for training work.

The datasets represent separate participants and tasks. The fusion labels describe synthetic scenarios without synchronized recordings of real incidents. Voice uses acted emotions, fall uses staged events and weakly localized training windows, and the physiological models were evaluated on limited participant samples. The Wav2Vec2 encoder and raw-signal deployment preprocessing are absent from the export. The prototype has no clinical or operational safety validation. Future work includes validated device feature extractors, freshness and signal-quality gates, synchronized prospective evaluation, and authenticated persistent session handling for application integration.
