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
- [ ] Verify live sensor readings, permission denial and stop cleanup on a physical device. Deployment succeeded on the RMX3999, but RakshaChetna was not in the foreground for runtime checks.

## Phase 6 · Academic demonstration and release review

- [ ] Run instrumented navigation, persistence, accessibility, sensor lifecycle, and failure-state tests on representative API levels.
- [ ] Verify permissions, data disclosure, backup and transfer, account deletion, and secure configuration.
- [ ] Validate debug and release builds and document supported devices, measured limitations, and demo steps.
- [ ] Prepare the academic demonstration and record results.
