# RakshaChetna

RakshaChetna is a native Android academic prototype for women's safety. It demonstrates a safety dashboard, foreground smartphone sensor monitoring, local trusted contacts, and a way to open the device's phone dialer from SOS.

## Prototype capabilities

- Splash and first-run onboarding lead to a local dashboard. The dashboard and manual emergency dialer remain available to guests. Configured builds support Supabase accounts.
- Live monitoring shows three-axis accelerometer and gyroscope values, magnitudes, and a rolling ten-second chart. It also shows validated internet, Wi-Fi, Bluetooth status, battery and local time.
- Location and microphone require separate opt-ins each session. GPS needs precise location permission. Network location can be shown with approximate permission when the device provides it. The microphone reports RMS, peak and zero-crossing rate from roughly 250 ms windows.
- Sensor snapshots and motion history stay in memory and are cleared on stop. The microphone uses a transient PCM buffer for feature calculation and never saves or uploads raw audio. No sensor data is sent to Supabase. A user-started foreground service can continue monitoring when the activity is hidden.
- Trusted contacts can be added, edited, and removed. Guest contacts and appearance preferences stay on the device and are excluded from app backup and device transfer. Signed-in contacts are stored separately in Supabase.
- Manual SOS opens the dialer, offers SMS drafts for trusted contacts, and can queue a private incident record.
- Home and Monitor show an experimental risk index, signal coverage, contributing factors and a session trend. Signed-in users can record incidents, sync them to FastAPI and view personal history and heat-map cells.

## Architecture

The single `:app` module uses Kotlin, Compose Material 3, Navigation Compose, Android ViewModel, coroutines, and StateFlow.

| Package | Responsibility |
| --- | --- |
| `core` | Shared prototype configuration |
| `domain.model` | Motion, contact, and appearance models and contact validation |
| `data.local`, `data.repository` | Private preferences, contact persistence and encrypted incident outbox with WorkManager synchronization |
| `data.remote` | Supabase Auth and contacts, plus typed FastAPI incident and reporting contracts |
| `sensors`, `services` | Android sensor providers, timestamped snapshots and foreground session lifecycle |
| `ai.detection`, `safetybrain` | Movement, acoustic and text detectors, device context, local fusion and bounded session risk history |
| `emergency` | User-directed phone dialer handoff |
| `ui` | StateFlow-backed ViewModel, screens, shared components, navigation, and theme |

## Supabase setup

1. Use the project's HTTPS `*.supabase.co` URL and its **publishable** key in the root, ignored `local.properties`, under `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY`. Keep the Android SDK configuration already managed by Android Studio. The publishable key is compiled into the APK and is safe for public clients when privileges and RLS are configured correctly. Use neither a secret key, a service-role key, nor a database password.
2. In the Supabase SQL Editor, execute these files once, in this exact order:
   1. [202612060001_private_safety_tables.sql](supabase/migrations/202612060001_private_safety_tables.sql)
   2. [202612060002_provision_accounts.sql](supabase/migrations/202612060002_provision_accounts.sql)
3. Keep the Data API enabled, the `public` schema exposed, automatic API grants disabled, and automatic RLS enabled. The migrations explicitly grant authenticated API access and enforce per-row ownership.
4. Under Authentication, enable Email and email/password signups, enable **Confirm email**, and add these exact URLs to **URL Configuration → Redirect URLs**:
   - `com.rakshachetna.app://auth/confirm`
   - `com.rakshachetna.app://auth/recovery`
5. Use the default confirmation and password recovery email links based on `{{ .ConfirmationURL }}`. Configure production SMTP or use permitted test recipients for the built-in email service. Request and open links on the same device and installation so PKCE can use its stored verifier.

### Verification after setup

Register and verify by email, sign in, restart the app to check restoration, then request a password reset and sign in with the new password. Check expired links, wrong credentials, offline logout and guest SOS. Create a remote contact as test account A, sign in as account B and verify that A's records never appear. Also verify direct Data API isolation for each private table with account A, account B and an anonymous request. Existing device contacts stay in guest storage and are never imported automatically. The app stores tokens and the PKCE verifier encrypted with Android Keystore in its no-backup directory.

## Sensor behavior

The Monitor tab starts a foreground session. Tap **Enable location** or **Enable microphone** to opt in, and allow Bluetooth status on Android 12+ if Android requests Nearby devices permission. The app does not scan or pair. Internet status follows Android's validation of the active network. Wi-Fi status is tracked independently of the default network.

Snapshots use a monotonic device clock and keep per-source timestamps. Motion older than 1.5 seconds, audio older than 2 seconds, and location older than 12 seconds are marked stale. Missing readings, accuracy, or speed are shown as unavailable. Device context refreshes roughly every 2 seconds. The day/night label uses local time (day is 06:00–17:59) without estimating sunlight.

On a real phone, move and rotate the device, enable location outdoors, and opt into microphone monitoring. Check that readings change, deny an optional permission to confirm the other sensors still run, then stop from the app or notification and verify readings clear. The experimental Brain uses these readings through the detection pipeline. Sensor values never trigger emergency actions.

## Intelligent detection

In **Monitor → Show detection results**, start monitoring for movement and context results, enable the microphone separately for sound classification, or run the manual offline text test at any time. Results identify the signal source, method, timestamp and availability. A heuristic event score of 1 means a configured pattern matched, and 0 means an evaluable pattern did not match. Missing signals have no score. The app reports no calibrated confidence for these methods.

| Module | Method and limits |
| --- | --- |
| Movement | Heuristics over up to five seconds of real accelerometer and gyroscope samples. Features include magnitude, variance, peak rotation and a quiet interval. A fall candidate requires low acceleration, a subsequent impact, nearby rotation and post-impact quiet. Shake looks for repeated directional reversals. Cadence and variation distinguish some walking and running from stationary phone behavior. Default thresholds in `MovementThresholds` are prototype settings. Carry position, a phone drop, sports, uneven cadence and missing sensors can cause missed or misleading results. |
| Acoustic | Google MediaPipe's YAMNet v1 uses 16 kHz mono windows of 15,600 samples and outputs 521 AudioSet scores. RakshaChetna displays the strongest monitored label above its 0.40 display threshold, covering shout, yell, children shouting, screaming, crying or sobbing, and infant crying. Scores describe model labels. Background sound, playback and ordinary human activity can produce matches. Offline English recognition is described below. |
| Emergency text | A Unicode phrase-matching baseline in English, Hindi and Marathi, with clause-level negation and ordinary or example context checks. It supports a limited phrase list and can miss paraphrases, transliteration or nuanced meaning. The manual input is neither saved nor uploaded. |
| Context | Summarizes available location source, local day/night, validated internet and phone movement. Missing inputs remain unknown. Area risk stays unassessed. `HeartRateSource` defines the future input contract for real wearable samples. |

### Model provenance and offline runtime

The [MediaPipe YAMNet model card](https://huggingface.co/litert-community/MediaPipe-AudioClassifier-YAMNet) documents the unmodified pretrained model and its **Apache License 2.0**. Gradle fetches the [pinned Google asset](https://storage.googleapis.com/mediapipe-models/audio_classifier/yamnet/float32/1/yamnet.tflite) and Apache license during a clean build, verifies SHA-256, and packages both with the APK. Bundled LiteRT 2.3.0 runs inference on the CPU without a paid API, a Google Play services runtime download, or a network connection on the phone. Capture and inference use the existing per-session microphone opt-in. Temporary waveform buffers are cleared after use. If the model cannot load, the monitor reports it unavailable and keeps feature measurements available.

Detection reports observable patterns. The Smart Safety Brain combines selected patterns into an experimental index. No detector confirms danger or sends automatic alerts.

## Smart Safety Brain

The foreground session re-evaluates the latest typed `DetectionResult` observations every 200 ms and publishes a `RiskSessionState` through StateFlow. It keeps up to 120 in-memory trend points, adding points at least one second apart or when a level changes. Stopping the session clears evidence, history and baseline and returns **Unassessed**. Authentication, microphone consent and manual SOS operate independently. The Monitor's text tester remains **test input only** and contributes no live points.

### Experimental fusion

The index is **round(sum of one contribution per independent family + correlation + persistence + eligible map adjustment)**, clamped to 0–100. A family selects its highest eligible alternative, so a fall, shake and abnormal impact driven by the same phone sensors do not add together. YAMNet labels share one acoustic family. Points are computed as **severity × reliability × freshness × contextual/persistence modifiers**. The reliability factors are engineering weights, and YAMNet scores gate candidate acoustic classes. Neither represents calibrated danger probability.

| Evidence | Severity × reliability | Conditions |
| --- | --- | --- |
| Possible fall | 50 × 0.80 | Counts a distinct impact once. Prolonged fresh inactivity adds 30 × 0.80 within the same motion contribution. |
| Sudden shake | 22 × 0.65 | Brief shake uses 65% of its weight. Brief shake during running adds no points. |
| Generic unusual motion | 20 × 0.60 | Running suppresses this candidate. Walking halves it. The personal baseline can reduce it by up to 4 points. |
| YAMNet screaming | 36 × 0.70 | Minimum model score 0.55. A single eligible window uses 75% of the weight. |
| YAMNet crying or sobbing | 18 × 0.60 | Requires multiple distinct eligible windows and a minimum score of 0.65. Ordinary shouting, yelling and infant crying contribute zero. |
| Dedicated emergency text | 38 × 0.85 | Reserved for an actual emergency-text input. The shipped app exposes only an isolated manual test. |
| Wearable detector | 28 × 0.55 | Future source, scaled by its supplied normalized severity if at least 0.50. |
| Verified geographical context | Up to 8 | Future source, requires a current location and existing distress evidence. It cannot create an assessment or qualify it for Critical. |

A fall, scream or dedicated emergency text must contribute at least 12 points to corroborate another family. Independent candidates within 7 seconds add **12** points. If both qualify as persistent, add **8** more and permit the Critical tier. Currently, sustained post-fall inactivity and multiple distinct scream windows can satisfy that paired persistence requirement. Local day/night and validated internet are displayed as context, with no independent risk weight. Unvalidated internet affects only the response availability explanation. The app does not assign risk to an area based on location alone and has no connected wearable or incident-map risk source.

### Time and coverage

- Default tier thresholds are **Low 0–24**, **Medium 25–54**, **High 55–79**, and **Critical 80–100** when independently persistent evidence qualifies. Without that corroboration the index is capped at 79. An index is produced only with fresh motion and acoustic coverage, or an active contribution of at least 8 points. Otherwise it is **Unassessed**. Low is not a guarantee of safety.
- Default freshness is full for 1.3 seconds, then declines linearly to zero at 4 seconds. A fall is weighted from its actual impact time, at full weight for 5 seconds and decaying to zero at 14 seconds. Post-fall inactivity needs 2.4 seconds of fresh quiet observations with gaps no longer than 1.1 seconds.
- Repeated patterns require at least three distinct observations spanning at least 1.6 seconds. The maximum inter-observation gap is 1.8 seconds for acoustic windows and 1.1 seconds for motion windows. Re-reading an identical or out-of-order timestamp cannot increase persistence. Motion and acoustic coverage require observations less than 3 seconds old. Context has a 12-second fusion lifetime and future wearable evidence a 6-second lifetime. Invalid, future or expired evidence does not count. Display timestamps more than two seconds ahead of the assessment are also rejected.
- With an existing assessment, escalation waits 1.2 seconds at the new target tier. De-escalation waits 3 seconds below the current threshold minus 5 points. Loss of adequate evidence clears the assessment immediately, and loss of independently persistent corroboration immediately clears a Critical level.
- The per-activity baseline tracks a running mean and variance of acceleration deviation from ordinary windows, at most once a second. After 12 usable observations of an activity, a deviation within two standard deviations of its mean can reduce only generic mild motion. Suspected distress is excluded from learning. This is session-local statistics, not trained ML.

Defaults live in `RiskConfiguration`. The thresholds and weights are prototype settings without real-world scientific validation. Phone drops, carrying position, background audio, unsupported phrases and missing permissions can cause misleading or missing detections. The Brain does not record evidence, persist risk history, send SMS or upload detector data.

## Background safety monitoring

Start explicitly in Home, Monitor or Profile. Android 13+ requires notification permission under this app's policy. Keep the monitoring notification channel enabled. The service is private, uses `START_NOT_STICKY`, and owns one sensor and inference session independently of the Activity. A fresh process starts idle. Stop from the notification, in the app, or by signing out. The public lock-screen notification contains a generic status and stop control.

On Android 14+ the base service uses `specialUse` for personal safety monitoring with phone motion and context. On older releases the base service has no typed prerequisite. The service promotes to `location` and, on Android 11+, `microphone` before enabling these inputs from a visible app after per-session opt-in. It declares the associated foreground service permissions plus `POST_NOTIFICATIONS`. Location and microphone use the existing while-in-use grants. There is no background location grant, wake lock, boot restart, or battery exemption. Type declarations may remain attached until the session ends, while opt-out immediately stops that input's collection.

Motion uses the existing approximately 20 Hz registration and bounded buffers. YAMNet runs once per 0.975-second audio window at most. Notification updates follow changes in the level or opt-in state. GPS and microphone inference can increase battery use. Battery Saver, suspended sensors, and manufacturer restrictions can pause readings or terminate the service. Check the notification and Monitor status after locking or minimizing; if monitoring stops, reopen RakshaChetna and start a new session. Low battery is shown in Monitor. No measured power or uninterrupted operation is claimed.

## Phase 8.1 · Detection diagnostics and offline speech

The user confirmed all seven Phase 8 background checks on the realme RMX3999. During separate testing, speech, abrupt phone motion and running produced an index around 10–12. No trace was captured for that run. The previous pipeline could not transcribe “Save me”; the phrase list also omitted it. Running suppressed generic unusual motion. A standalone impact could contribute 12 points, and a brief shake about 9.3. Both are below Medium (25). A fall candidate still requires low acceleration, impact, rotation and post-impact quiet.

Expand **Developer diagnostics** in Monitor for current and peak motion, event scores and timestamps, YAMNet's five highest labels, fusion factors and adjustments, rejected or expired evidence, and recent session events. The timeline holds up to 60 changes, with the newest 15 visible. Stop clears it. No raw audio, transcript, or diagnostics are saved or uploaded.

[Alpha Cephei Vosk](https://alphacephei.com/vosk/models) runs the Apache-2.0 Small US English 0.15 model through Vosk Android 0.3.75 and JNA 5.18.1. The build packages a SHA-256-pinned model archive of about 41 MB. The app stages only model files in no-backup storage. Vosk and YAMNet consume the same in-memory 16 kHz mono PCM stream during microphone opt-in. Vosk uses finalized utterances and the existing text rules. The app does not use cloud speech recognition. Spoken Hindi and Marathi are unsupported in this build. The manual text tester still supports all three languages and contributes no live risk points. The full speech vocabulary lets the classifier see negated or ordinary phrases. Accents, noise, television audio, quoted language, and gaps in capture can still cause errors.

| Calibration | Previous | Revised |
| --- | --- | --- |
| Spoken emergency phrases | No speech input | One supported utterance contributes 14 points. Two distinct matched utterances 0.6–8 seconds apart contribute 30. Weight is full for 4 seconds, then decays to zero by 8 seconds. |
| YAMNet and speech | YAMNet only | Strongest contribution wins within the shared microphone family. Repeated speech can corroborate independent evidence. |
| Abrupt phone impact | Up to 12 generic motion points | 28 points when an impact of at least 24 m/s² is followed by 2.4 seconds of measured inactivity. This remains an unconfirmed phone impact and does not qualify as a fall for corroboration. |
| Independent corroboration | 5 seconds | 7 seconds. Bonuses remain 12 for corroboration and 8 for paired persistence. |
| Other thresholds | Tiers 25/55/80, YAMNet display 0.40, scream 0.55, crying 0.65 | Unchanged. Persistent crying remains eligible under its existing rules. |

Motion still targets approximately 20 Hz. YAMNet still runs once per 15,600 samples, roughly 0.975 seconds at 16 kHz, and its scores are class scores. Risk dwell and hysteresis remain unchanged. All weights are experimental and require physical retesting. The Brain never performs automated emergency actions.

## Android–FastAPI incident integration

Supabase Auth remains the source of the Android session. The incident client sends the current access token, verifies its UUID at `GET /api/v1/auth/me`, and checks the active session again before using that token. On a 401 it asks the Supabase SDK to refresh once for the same account. It does not send refresh tokens to FastAPI or enable request, token, or payload logging.

### Configure the backend URL

The debug default is `http://127.0.0.1:8000/api/v1` through ADB reverse. Debug allows cleartext only for loopback. Set `FASTAPI_DEBUG_BASE_URL` in ignored `local.properties` to override it. The legacy `FASTAPI_BASE_URL` property remains a debug fallback. Release uses the fixed hosted HTTPS endpoint and works without USB or a local server.

For local development, use the existing migrated backend. In VS Code, open PowerShell at `C:\Users\hp\OneDrive\Desktop\RakshaChetna` and start the server using the restricted runtime environment. Use another terminal for ADB after authorizing USB debugging on the phone.

```powershell
$runtimeFile = Join-Path $env:LOCALAPPDATA 'RakshaChetna/backend-connections/runtime.env'
.\.venv\Scripts\python.exe -m uvicorn app.main:app --env-file $runtimeFile --host 127.0.0.1 --port 8000 --no-access-log
```

```powershell
adb devices
adb reverse tcp:8000 tcp:8000
```

Use `/api/v1/health` and `/api/v1/health/db` for unauthenticated health probes. The backend's `ANDROID_INTEGRATION.md` covers the authorized identity smoke check, OpenAPI and phone acceptance. Revision `0002_incident_storage` is already applied to the existing project. Remove the tunnel with `adb reverse --remove tcp:8000` when finished.

### Incident records and synchronization

Open **Incident history** from Home or Profile to record an incident, browse paginated history, inspect details, resolve, reopen, or delete. Use **SOS → Save SOS record** to save an SOS separately from opening the dialer. Location defaults off per record and requires a fresh reading, enabled location monitoring and a current Android permission. The client sends the risk level and includes the available experimental index and detector category names in the allowed summary field. It omits coordinates when consent or a valid reading is absent. Raw readings, audio, speech transcripts and contacts stay off this API.

New incidents are written to an account-scoped Android Keystore-encrypted queue in no-backup storage. Network-constrained WorkManager jobs send stable UUIDs and unchanged bodies, so a lost acknowledgment can replay the original create. Jobs check the current account and retain that account's pending records across sign-out. They use exponential backoff with jitter and persist the backend's `Retry-After` deadline. Permanent validation, conflict and deleted-ID responses require review. Status changes, deletion, reporting and alert intent actions need connectivity. Synced incident views are held in memory. The dialer, sensor collection and inference are independent of sync.

The **Map** tab shows the signed-in account's report and coarse high/critical incident cells returned by the backend. The cell counts describe personal history. An empty map leaves area risk unknown. SOS details can record and list call intents, with delivery displayed as **Not sent**. Evidence details list and remove metadata, and the typed client provides a metadata-only create operation for future recording. Android does not capture or upload evidence in this phase.

### Integration verification

The debug APK, instrumentation APK, debug lint and all 51 JVM tests passed. The JVM suite includes 13 integration tests for contract parsing, identity and token refresh, account-scoped queues, duplicate prevention and retry handling. Local FastAPI and database probes returned HTTP 200, and the unauthenticated identity route returned HTTP 401.

All six tests passed on the API 37 emulator. They covered ADB reverse, debug-only cleartext policy, encrypted outbox persistence and account isolation, background monitoring and notification stop, YAMNet, Vosk and app identity. The latest APK was installed and launched on the realme RMX3999, and its SHA-256 matched the local build. The phone's package verifier denied installation of the separate instrumentation APK.

On the realme, the existing Supabase session restored after an app force-stop. Signed-in incident history, report and heat map loaded through FastAPI. One location-free incident was queued with ADB reverse removed, survived a cold restart, then synced once after the tunnel was restored and sync was requested. The report moved from zero to one incident, and the heat map returned no qualifying cells. Incident details, resolution and deletion succeeded after retrying intermittent request failures. The test record was removed. Trusted contacts reloaded for the signed-in account. Monitoring remained active while the app was minimized and stopped on request, with location and microphone off. No emergency action was taken.

A live second-account switch, deliberate duplicate HTTP replay and populated map cells remain unverified. The automated suite covers account-scoped queue behavior, stable-ID retries and parsing of populated cells.

### Emergency response and safety preferences

**Profile → Safety preferences** separates device-only behavior from the account's Supabase `share_location_on_sos` preference. Experimental foreground prompts are off by default. Low and unassessed reset the check-in episode. Medium remains visible in the risk panel. High and critical can show one check-in per episode with a 10–60 second countdown. Confirm opens the SOS options. Timeout leaves the check-in visible with no outbound action. Cancel dismisses it. Manual SOS remains available regardless of the score.

The SMS composer works without a backend. The user reviews the recipient and text and sends from their messaging app. Location defaults off per draft and requires a permitted fix no older than 30 seconds. The app can report a composer request, failure or unavailability. Android does not provide sending or delivery results for this handoff. Carrier availability still applies.

With monitoring stopped, SOS offers foreground audio recording with microphone permission. It stops on leaving or after 60 seconds. Up to 20 files remain in that account’s private no-backup directory until deleted. SOS shows each recording’s timestamp and duration, with play, pause and individual deletion. In synced SOS details, choose a specific recording to share its hash, size and timestamp. The metadata ID is stable for that SOS and recording, so retrying uses the same ID. Audio stays on-device. Camera capture remains deferred.

Emergency response verification passed debug build and lint, 54 JVM tests including three response and handoff tests, and six API 37 instrumentation tests. The realme RMX3999 rejected the updated debug APK with `INSTALL_FAILED_VERIFICATION_FAILURE`. The new recording, composer and Supabase preference flows still need physical-device acceptance. No calls or messages were sent.

### Analytics, wearable, and debug checks

The personal report and map support 7-, 30-, and 90-day windows. The paired wearable screen reads live heart rate from a bonded Bluetooth LE device that exposes the standard Heart Rate Service. The connection and reading are cleared when leaving the screen. Wearable data stays on-device and does not affect the risk estimate.

Debug builds include local High and Critical fixtures under Safety preferences. They reuse the check-in dialog and have no emergency actions. Release builds compile an empty implementation. The recording list removes one selected private file after confirmation. Synced metadata is managed separately.

### Follow-up detection calibration

Finalized English Vosk utterances can count a clean sequence of explicit requests such as “save me help me” as repeated evidence. Ordinary, quoted, and negated language remains subject to text rules. Hindi and Marathi additions apply to text input only. The installed speech model is English. Vosk and YAMNet still contribute at most one microphone signal.

An ambiguous motion impact now needs a 24 m/s² peak and a rise of at least 9 m/s² between adjacent fresh samples. For impact-only evidence, sustained inactivity must begin within three seconds. It can corroborate a separate persistent signal, while an isolated impact or a single vocalization cannot earn that bonus. YAMNet may retain a scream score at or above 0.55 when the strongest vocal label exceeds it by at most 0.08. Risk thresholds and score weights are unchanged.

In the positive trace, repeated speech and corroborated motion reached an index of 70 and crossed into High after the configured 1.2-second dwell from the first combined evaluation. The negative fixtures cover ordinary movement, contextual phrases, and a single vocal event paired with an ambiguous impact. These are controlled tests, not measured end-to-end recognition latency or real-world accuracy.

### Offline contacts and history

The app keeps encrypted, account-scoped snapshots of successfully loaded trusted contacts and incident history in Keystore-backed no-backup storage. It marks cached views as potentially stale and refreshes contacts when validated connectivity returns. The history snapshot holds up to 500 loaded rows. Earlier pages may require loading online. Existing outbox rules still govern offline SOS records, including retry timing and permanent failures. A pending record already visible as synchronized is shown once. Contact writes, evidence metadata uploads and server incident edits still require connectivity. Signing out hides account data immediately, and a different account cannot open the previous account's snapshots or recordings.

## Release candidate

Release uses `https://rakshachetna-backend.onrender.com/api/v1`. Supabase authentication still uses the project's public URL and publishable key. Keep private keys and credentials outside the app.

Render Free can pause idle services. Android allows up to 70 seconds for an individual hosted request with a five-second connect timeout, and retains network-constrained queue retries, backoff and `Retry-After` handling. There is no keep-alive polling. Manual emergency controls remain independent of hosting. [Render Free service behavior](https://render.com/docs/free#spinning-down-on-idle)

Build the candidate with `gradlew.bat :app:assembleRelease :app:lintRelease`. The default release artifact is unsigned. Use Android Studio's **Generate Signed App Bundle or APK** with the project owner's release key for final distribution. Keep the key outside the repository. Before distribution, test the signed APK against the actual hosted HTTPS origin with an authorized account.

## Build

Use Android Studio or the Gradle wrapper. The repository uses Gradle 9.6.0, AGP 9.5.3, a Java 25 Gradle daemon, and Android SDK 37. The Kotlin and Compose compiler pin is 2.4.0 to read the metadata in LiteRT 2.3.0. The minimum device API is 26. Configure the SDK locally through Android Studio or `ANDROID_HOME`.

```powershell
.\gradlew.bat :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

On macOS or Linux, use `./gradlew` with the same task names. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Use an emulator or device to exercise onboarding, navigation, sensor availability, theme selection, contacts, and the SOS dialog. A physical device is preferable for testing actual motion events.

See [DEVELOPMENT_CHECKLIST.md](DEVELOPMENT_CHECKLIST.md) for phase status and the roadmap.
