# RakshaChetna

RakshaChetna is a native Android academic prototype for women's safety. It demonstrates a safety dashboard, foreground smartphone sensor monitoring, local trusted contacts, and a way to open the device's phone dialer from SOS.

## Prototype capabilities

- Splash and first-run onboarding lead to a local dashboard. The dashboard and manual emergency dialer remain available to guests. Configured builds support Supabase accounts.
- Live monitoring shows three-axis accelerometer and gyroscope values, magnitudes, and a rolling ten-second chart. It also shows validated internet, Wi-Fi, Bluetooth status, battery and local time.
- Location and microphone require separate opt-ins each session. GPS needs precise location permission. Network location can be shown with approximate permission when the device provides it. The microphone reports RMS, peak and zero-crossing rate from roughly 250 ms windows.
- Sensor snapshots and motion history stay in memory and are cleared on stop. The microphone uses a transient PCM buffer for feature calculation and never saves or uploads raw audio. No sensor data is sent to Supabase. Monitoring stops when the activity is no longer visible.
- Trusted contacts can be added, edited, and removed. Guest contacts and appearance preferences stay on the device and are excluded from app backup and device transfer. Signed-in contacts are stored separately in Supabase.
- The SOS dialog can open the phone dialer. A user must enter a number and place the call. The app does not send an alert, share location, or contact a responder.
- Risk score, severity, heat map data, and incident recording are unavailable. AI detection and background monitoring remain unavailable.

## Architecture

The single `:app` module uses Kotlin, Compose Material 3, Navigation Compose, Android ViewModel, coroutines, and StateFlow.

| Package | Responsibility |
| --- | --- |
| `core` | Shared prototype configuration |
| `domain.model` | Motion, contact, and appearance models and contact validation |
| `data.local`, `data.repository` | Private preferences and contact persistence |
| `data.remote` | Supabase client and authenticated contacts data source |
| `sensors`, `services` | Android sensor providers, timestamped snapshots and foreground session lifecycle |
| `ai.detection`, `safetybrain` | Explicit detection availability and unassessed risk representation |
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

On a real phone, move and rotate the device, enable location outdoors, and opt into microphone monitoring. Check that readings change, deny an optional permission to confirm the other sensors still run, then stop or leave the app and verify readings clear. Sensor values never trigger risk scoring or SOS.

## Build

Use Android Studio or the Gradle wrapper. The repository uses Gradle 9.6.0, AGP 9.5.3, a Java 25 Gradle daemon, and Android SDK 37. The minimum device API is 26. Configure the SDK locally through Android Studio or `ANDROID_HOME`.

```powershell
.\gradlew.bat :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

On macOS or Linux, use `./gradlew` with the same task names. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Use an emulator or device to exercise onboarding, navigation, sensor availability, theme selection, contacts, and the SOS dialog. A physical device is preferable for testing actual motion events.

See [DEVELOPMENT_CHECKLIST.md](DEVELOPMENT_CHECKLIST.md) for phase status and the roadmap.
