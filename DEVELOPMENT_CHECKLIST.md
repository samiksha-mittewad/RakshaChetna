# Development checklist

## Phase 1 · Application foundation

- [x] Verify the `android` branch and preserve existing Git exclusions.
- [x] Organize the single app module into UI, domain, data, sensor, safety, and service responsibilities.
- [x] Add Material 3 light and dark themes, reusable UI components, and bottom navigation.
- [x] Add splash, onboarding, account, dashboard, monitoring, map, contacts, history, and settings destinations.
- [x] Persist onboarding, appearance, and local trusted contacts.
- [x] Show real motion sensor availability and reception status with user-controlled foreground monitoring.
- [x] Add SOS phone-dialer handoff and explicit unavailable states for undelivered capabilities.
- [x] Add project development rules and build documentation.
- [x] Pass debug build, debug lint, and JVM unit tests.

## Phase 2 · Data and user journeys

- [ ] Define incident and verified map data schemas, access control, retention, and deletion rules.
- [ ] Connect authorized remote sources, handle offline and error states, and validate map provenance before displaying risk information.
- [ ] Add an incident recording workflow and show genuine records in history.

## Phase 3 · Detection and emergency integrations

- [ ] Define supported inputs, permission needs, consent, and sensor collection windows.
- [ ] Validate a motion detection model or rules with consented evaluation data and measure false positives and false negatives.
- [ ] Define how the Smart Safety Brain handles missing, stale, or conflicting signals and reports uncertainty.
- [ ] Add a user-consented foreground service if background monitoring is required. Verify notification, stop controls, platform restrictions, and battery impact.
- [ ] Select an emergency delivery provider and confirm recipients, consent, acknowledgements, failure, retry, and cancellation behavior.
- [ ] Run end-to-end emergency tests with test recipients and verify actual delivery before enabling claims of delivery.

## Phase 4 · Database and authentication

- [x] Configure the Supabase client and publishable key through ignored local configuration.
- [x] Implement the email/password, confirmation, recovery and session flows.
- [x] Prepare SQL migrations for private profiles, contacts and safety preferences.
- [x] Separate account-backed contacts from guest device contacts.
- [x] Document dashboard settings and the SQL execution order.
- [x] Apply both Supabase SQL migrations and configure authentication and redirect URLs. Confirmed by the user.
- [x] Verify registration and sign-in on the realme RMX3999. Confirmed by the user.
- [ ] Live-verify password recovery, session restoration, token refresh and database isolation.
- [x] Pass debug build, lint and JVM tests for this phase. All six JVM tests passed.
- [x] Normalize recognized Supabase API URL suffixes before validation and verify both generated debug configuration fields are populated.

## Phase 5 · Smartphone sensor integration

- [x] Add foreground motion, GPS/fallback location, microphone features, connectivity, Bluetooth, battery and time providers.
- [x] Publish timestamped snapshots with bounded motion history, stale detection and source status.
- [x] Add live readings and motion charts, per-session microphone and location consent, and cleanup on stop.
- [x] Keep sensor data in memory and preserve manual SOS and authentication.
- [x] Pass debug build, lint and JVM unit tests. All 10 tests passed, including four sensor tests.
- [x] Install the sensor-enabled debug build on the realme RMX3999 through Android Studio.
- [x] Physical sensor checks on the realme RMX3999. Confirmed by the user.

## Phase 6 · Intelligent detection

- [x] Add timestamped movement features and heuristic activity, fall, shake and unusual-motion analysis.
- [x] Bundle the pinned YAMNet model and expose local acoustic classifications during opt-in microphone monitoring.
- [x] Add rule-based emergency text testing for English, Hindi and Marathi.
- [x] Expose unified detection results and device context without risk scoring or automatic alerts.
- [x] Pass debug build, lint and JVM tests. All 19 tests passed, including nine Phase 6 tests.
- [x] Verify the YAMNet asset checksum and Apache license in the debug APK.
- [x] Verify YAMNet model loading and CPU inference on an API 37 Android emulator using synthetic input without microphone access.
- [ ] Validate prototype thresholds on representative, consented real-world data.

## Phase 7 · Context-aware multimodal risk assessment

- [x] Add typed detector evidence, monotonic timestamps and a local Smart Safety Brain.
- [x] Fuse independent modalities with bounded temporal evidence, expiration, hysteresis and a session-only movement baseline.
- [x] Show index, level, evidence, coverage, transitions and session trend on Home and Monitor.
- [x] Keep text testing separate from live risk and preserve the independent SOS dialer.
- [x] Prepare wearable and verified geographical risk source interfaces.
- [x] Pass debug build, lint and JVM tests. All 33 tests passed, including 14 Phase 7 tests. The debug Android test APK also assembled.
- [ ] Validate thresholds, carrying conditions and acoustic false positives with consented real-world data.

## Phase 8 · Continuous background safety monitoring

- [x] Move the existing collection and fusion session into a user-started foreground service.
- [x] Add private monitoring notification, stop action and per-session optional sensor promotion.
- [x] Share service state across Home, Monitor and Profile and clear session state on shutdown.
- [x] Pass debug build, lint and JVM tests. All 35 JVM tests passed and the Android test APK assembled.
- [x] Verify minimized snapshot updates and notification stop cleanup on the API 37 emulator. The YAMNet inference smoke test also passed.
- [x] Physical background monitoring checks on the realme RMX3999 passed, as confirmed by the user.
- [ ] Measure battery impact and verify device-specific restrictions on the realme RMX3999.

## Phase 8.1 · Detection diagnostics and calibration

- [x] Record the user's confirmation that all seven Phase 8 physical background monitoring checks passed on the realme RMX3999.
- [x] Investigate the reported LOW reading around 10–12 during repeated “Save me,” abrupt phone motion, and running.
- [x] Add live diagnostics and bounded, local session events.
- [x] Add offline English Vosk recognition and deduplicated microphone fusion.
- [x] Pass the debug build, lint, and 38 JVM tests. Assemble the Android test APK.
- [x] Pass three API 37 emulator tests for Vosk model loading and silence decoding, YAMNet inference, and background monitoring with notification stop.
- [ ] Repeat the original scenario on the physical device and evaluate false positives from conversation and playback.

## Phase 8.5 · Android–FastAPI integration

- [x] Add debug ADB reverse configuration and HTTPS configuration for hosted builds.
- [x] Reuse Supabase Auth for bearer tokens, same-account refresh and backend identity verification.
- [x] Connect incident creation, SOS records, details, pagination, status updates and deletion.
- [x] Persist an encrypted account-scoped create queue and retry with stable UUIDs, WorkManager and `Retry-After`.
- [x] Display backend personal reports, thresholded heat-map cells, call intent status and evidence metadata.
- [x] Verify the local API and database health probes return HTTP 200 and unauthenticated identity returns HTTP 401.
- [x] Fix map coordinate formatting and pass debug assembly, debug lint, all 51 JVM tests and instrumentation APK assembly. The suite includes 13 integration tests.
- [x] Pass all six API 37 emulator tests, including the local API tunnel, encrypted queue persistence and isolation, and background monitoring with notification stop.
- [x] Detect the realme RMX3999 over ADB, configure USB reverse on TCP port 8000, install and launch the debug app, and confirm the installed APK matches the local build.
- [ ] Run the instrumentation APK on the realme. The phone returned `INSTALL_FAILED_VERIFICATION_FAILURE` for the separate test APK.
- [x] On the realme, verify session restoration, authenticated history and report reads, and the private heat map's empty state.
- [x] Verify a location-free incident survives a cold restart with the FastAPI tunnel disconnected and appears exactly once after reconnection and a sync request.
- [x] Open, resolve and delete the synthetic incident. Confirm the account's history is empty again. Intermittent backend request failures cleared on retry.
- [x] Reload trusted contacts and verify the foreground monitoring service persists when the realme app is minimized. Stop the test session with microphone and location off.
- [ ] Verify a live second-account switch, a deliberate identical HTTP replay and rendering of qualifying nonempty map cells. Automated tests cover account isolation, stable-ID replay and populated map parsing.
- [x] On the realme, verify the authorized Supabase SOS location preference reads and updates. Restore the original Off value.
- [x] Verify hosted HTTPS liveness and database readiness (200) and missing credentials (401). Backend operator also verified ES256 identity and authenticated incident reads.

## Emergency response and evidence

- [x] Connect experimental risk to opt-in foreground check-ins with countdown, cancellation and SOS review.
- [x] Preserve the dialer and offline SOS queue. Add user-confirmed SMS composer handoff with per-message location consent.
- [x] Add foreground private audio recording, deletion, and explicit attachment of metadata to a synced SOS.
- [x] Add device countdown and prompt preferences plus account-scoped Supabase preference editing.
- [x] Pass debug build, lint, 54 JVM tests and six API 37 emulator tests.
- [x] Confirm the updated APK is installed on the realme by SHA-256 and launch its main activity.
- [x] Open manual SOS on the realme, start and stop private audio, observe the saved indicator, and queue a location-free synthetic SOS. No call or SMS was initiated.
- [ ] Finish evidence metadata sync and delete only the test recording. The realme reached FastAPI over ADB reverse and database health returned HTTP 200. Protected history still returned the app's sign-in error after the test account signed in again. The synthetic SOS and recording were retained. Windows was 532 seconds behind HTTPS UTC. FastAPI validates JWT issued-at timestamps. Windows Time was stopped and the current session could not start it.
- [x] On the realme, open a populated SMS draft in the system composer for the designated test contact and leave it unsent.
- [x] Add individual account-scoped recording deletion with confirmation, replacing bulk deletion.
- [x] Add High and Critical countdown fixtures in the debug source set. The release implementation is empty and the fixture never enters response orchestration.
- [x] Verify both debug fixtures on the realme. Each displayed its own 20-second countdown at 16 seconds after opening and returned the corresponding cancelled outcome after tapping I’m safe. No emergency actions occurred.
- [x] Diagnose the realme install rejection. ADB was authorized, the installed and candidate APK signing certificates matched, and the primary user had no effective installation restriction. ADB install verification was enabled. The verifier's specific reason remains unknown. After reconnecting, the installed APK matched the verified build. Fresh emergency response JVM tests passed.
- [ ] Verify carrier sending and delivery only in a separately authorized test. Current composer path exposes handoff status.
- [ ] Add foreground camera evidence capture if needed.

## Personal analytics and wearable

- [x] Add 7-, 30- and 90-day windows for personal incident reports and private heat-map cells.
- [x] Add a foreground screen for paired BLE devices offering the standard Heart Rate Service. Clear stale or disconnected readings, keep them local and leave the risk score independent.
- [ ] Verify a complete connection and notification stream with an actual compatible wearable.

## Follow-up detection calibration

- [x] Recognize clean repeated English requests inside one finalized utterance and expand localized text patterns without changing the installed speech model.
- [x] Separate recent acceleration impulses from gradual motion and require prompt inactivity before an ambiguous impact can corroborate persistent independent evidence.
- [x] Cover combined evidence, dwell, lone vocalization, contextual speech and overlapping YAMNet labels with JVM fixtures.
- [x] Pass debug assembly, lint and JVM tests. Three API 37 emulator tests passed for the countdown timer and local YAMNet and Vosk smoke checks.
- [x] Verify the installed app on the realme matches the calibration APK by SHA-256.
- [ ] Run the representative physical calibration scenarios.
- [x] Verify corrected host UTC and authenticated FastAPI history on the realme. Strict JWT validation was preserved.
- [ ] Complete synthetic SOS evidence metadata attachment and individual test recording cleanup. The authenticated queue was still awaiting synchronization during checks, and the phone subsequently locked. On follow-up, the tunnel was restored and sync requested. Android reported a thermal stop and scheduled the WorkManager retry about 40 minutes out. The test recording was retained. A subsequent check found thermal status 0 with no override. The in-app Request sync control acknowledged the request, and JobScheduler still showed an unsatisfied timing constraint with about 35 minutes remaining.
- [ ] Capture representative phone and speech validation traces for latency, missed detections and false positives.

## Offline access and recordings

- [x] Cache synchronized contacts and loaded incident history in account-scoped encrypted no-backup storage.
- [x] Show stale cache, queued records, synchronized records, and rejected records. Refresh contacts on restored validated connectivity.
- [x] Add private play/pause, recording timestamps and durations, individual deletion, and explicit recording selection for SOS metadata.
- [x] Pass debug and unsigned release builds, both lint variants and JVM tests. API 37 emulator tests reopened encrypted contact/history snapshots and the durable queue and confirmed account isolation.
- [x] On the API 37 emulator, create one guest test recording, verify its timestamp and duration, exercise play/pause, and confirm the individual deletion removes it from the list.
- [x] User confirmed all 13 physical acceptance checks passed on the updated signed APK, including the offline contacts and history, reconnect refresh, account isolation, and individual recording controls acceptance batch.
- [x] User confirmed the signed APK passed the physical acceptance batch covering selected-recording metadata sync. Raw audio stays on-device.

## Phase 9 · Academic demonstration and release review

- [ ] Run instrumented navigation, persistence, accessibility, sensor lifecycle, and failure-state tests on representative API levels.
- [ ] Verify permissions, data disclosure, backup and transfer, account deletion, and secure configuration.
- [x] Generate debug and unsigned release APKs. Pass debug and release lint, JVM tests and instrumentation APK assembly. Inspect release APK for debug fixture, loopback URL and debug network policy markers.
- [x] Step 16. Configure the hosted HTTPS release endpoint, preserve debug configuration and Supabase Auth, and allow bounded Render cold starts.
- [x] Pass debug and release builds, both lint tasks and JVM tests. Inspect unsigned release DEX and resources for the hosted URL, debug markers and common private credential patterns.
- [x] User verified the prior signed release without USB: hosted sign-in, online history, contact create/delete across sign-out and sign-in, and offline SOS replay after reconnect.
- [x] Accepted the updated signed APK as a stable Android development checkpoint based on the user's 13 passing physical acceptance checks.
- [ ] Track signed-device token-refresh fault injection separately. The acceptance report does not include per-case traces.
- [ ] Record representative physical calibration scores and end-to-end latency for the demo.
- [ ] Prepare the academic demonstration and record results.
