# RakshaChetna — Frontend

> **Context-aware multimodal AI framework for women's safety, continuous risk assessment, and adaptive emergency response.**

RakshaChetna is a Flutter application that continuously monitors a user's safety using multimodal signals (voice, movement, heart rate, location, connectivity, and context), assesses risk through a **Smart Safety Brain**, and triggers adaptive emergency responses — all without depending on manual SOS activation.

This repository contains the **frontend** (Flutter mobile + Flutter Web admin dashboard). The backend and ML modules live in separate workstreams.

---

## 📱 Project at a glance

| Item | Detail |
|---|---|
| **Course** | Computer Engineering — Semester I, AY 2026-27 |
| **Group** | TY_CS_H11 |
| **Guide** | Prof. Sonali Deshmukh |
| **SDG alignment** | SDG 5 (Gender Equality), SDG 11 (Sustainable Cities), SDG 9 (Innovation) |
| **Platform** | Flutter (Android, iOS, Web) |
| **Primary demo target** | Chrome (for quick iteration) |

---

## 🎯 Project goals (from the synopsis)

1. **Continuous** safety assessment using multimodal data — not just manual SOS.
2. **AI-based detection** of voice stress, abnormal movement, fall, physiological changes, and location context.
3. **Smart Safety Brain** that fuses signals into a risk score → **Low / Medium / High / Critical**.
4. **Adaptive emergency response** — user warnings, trusted-contact alerts, live location, offline SMS fallback, evidence recording.
5. **Dynamic safety heat map** that reflects changing area risk using severity, recency, and frequency.
6. **Real-time dashboard + analytics** for users and administrators.

---

## 🏗️ Architecture

```
┌──────────────────────────────────────────────────────────────────────┐
│                          Flutter Frontend                            │
│                                                                      │
│  ┌─────────────┐   ┌──────────────┐   ┌───────────────────────────┐ │
│  │  Simulator  │──▶│  Providers   │──▶│  Screens / Widgets        │ │
│  │  (scenarios)│   │  (Riverpod)  │   │  Home · Monitor · Map     │ │
│  └─────────────┘   └──────────────┘   │  Contacts · Emergency     │ │
│                          ▲             │  Incidents · Admin         │ │
│                          │             │  Safe Zones · Settings    │ │
│                          │             └───────────────────────────┘ │
│                          │                                           │
│             ┌────────────┴────────────┐                             │
│             │  Mock data + services   │                             │
│             │  (replaceable w/ API)   │                             │
│             └─────────────────────────┘                             │
└──────────────────────────────────────────────────────────────────────┘
```

**Design principles**

- **Modular**: every screen, model, provider, and widget is independent and replaceable.
- **Provider-driven**: Riverpod holds all shared state (contacts, incidents, safe zones, feedback, simulator).
- **Mock → real**: mock data files are the single swap point for backend integration.
- **Explainable AI**: the Smart Safety Brain shows exactly which signals contributed to the score.

---

## 🧠 Smart Safety Brain (Phase 3)

The fusion logic lives in `lib/models/scenario.dart` → `SmartSafetyBrain.assess()`.

**Weighted signals:**

| Signal | Weight |
|---|---|
| Voice stress | 0.35 |
| Movement | 0.25 |
| Heart rate | 0.20 |
| Speed | 0.10 |
| Area risk | 0.10 |

**Context modifies raw signals:**
- High heart rate while **running** → scaled down (activity matches).
- **Night** multiplies voice + movement contributions.
- **Area risk** from the heat map feeds in but never triggers alone.

**Output:**
- Risk score (0–100)
- Risk level (Low / Medium / High / Critical)
- Ordered list of contributions with weights (used in the Simulator's explainability panel)

---

## 📂 Project structure

```
frontend/
├── android/            Android platform files
├── ios/                iOS platform files
├── web/                Flutter Web host
├── lib/
│   ├── core/           App colors, theme, router, risk levels
│   ├── mock_data/      Seed data (contacts, incidents, zones, feedback, scenarios)
│   ├── models/         Contact, Incident, IncidentRecord, SafeZone, Scenario, Feedback
│   ├── providers/      Riverpod notifiers (contacts, incidents, safe zones, feedback, simulator, theme)
│   ├── screens/
│   │   ├── admin/      Admin Dashboard (wide, desktop-style)
│   │   ├── auth/       (placeholder)
│   │   ├── contacts/   Trusted contacts + form sheet
│   │   ├── emergency/  SOS countdown → active alert → resolved
│   │   ├── home/       Risk gauge + sensor status + SOS button
│   │   ├── incidents/  History + detail + rating
│   │   ├── map/        Safety heat map (flutter_map)
│   │   ├── monitoring/ Live signal monitoring
│   │   ├── safe_zones/ Safe Zones list + map picker
│   │   ├── settings/   Theme, permissions, privacy, dev tools
│   │   └── simulator/  Scenario picker + Smart Safety Brain demo
│   ├── services/       risk_grid.dart (heat map computation)
│   ├── widgets/        Reusable widgets (risk_gauge, sos_button, timeline, sparkline…)
│   └── main.dart
└── pubspec.yaml
```

---

## 🚀 Setup & run

**Requirements**
- Flutter SDK 3.x (stable)
- Chrome (for web) or an Android emulator / device
- VS Code or Android Studio

**Install & run**

```bash
git clone https://github.com/samiksha-mittewad/RakshaChetna.git
cd RakshaChetna/frontend
flutter pub get
flutter run -d chrome          # or: flutter run -d <device-id>
```

**Recommended Chrome size**
- For the mobile UI: keep the window narrow (≤ 480 px logical width). The app centers itself at max 480 px.
- For the Admin Dashboard: widen the window (≥ 1200 px) — the dashboard is designed as a wide, desktop-style layout.

---

## 📱 Screens

| Screen | Purpose | Status |
|---|---|---|
| **Home** | Risk gauge, monitoring status, SOS button | ✅ Real, driven by Simulator |
| **Monitor** | Live heart rate, movement, voice stress, speed charts | ✅ Simulated, real sensor swap pending |
| **Map** | Heat map with risk grid, safe zones, time-decay preview | ✅ Real computation on mock incidents |
| **Contacts** | Add / edit / remove trusted contacts | ✅ Real, in-memory |
| **Emergency** | SOS countdown → active alert → resolved | ✅ Real (alerts simulated) |
| **Incident History** | List of past incidents, filter by severity | ✅ Real, backed by `incidentsProvider` |
| **Incident Detail** | Timeline, contacts, checksum, false-alarm toggle, **rating** | ✅ Real, feeds Admin Feedback |
| **Safe Zones** | Manage geofences with map-based picker | ✅ Real, shared with Map |
| **Settings** | Theme, permissions, privacy, developer tools | ✅ Real toggles, permissions simulated |
| **Simulator** | Force scenarios, see Smart Safety Brain output | ✅ Real fusion logic |
| **Admin Dashboard** | Overview, incidents table, analytics, areas, feedback | ✅ Real, driven by providers |

---

## 🧪 Demo flow

1. **Home** → tap the **Simulator** icon (flask, top-right).
2. Cycle through: **Resting → Walking → Running → Night walk → Distress → Fall detected**.
   - Watch the risk gauge change colors and the **Smart Safety Brain** panel reorder contributions.
   - Note that **Running** stays Low despite heart rate 148 — context matters.
3. Back to **Home** → tap **SOS** → let the 10-second countdown finish (or tap *Send now*).
4. On the Emergency screen → wait a few seconds → tap **I'm safe, end alert**.
5. Home → tap the **history icon** → tap your new incident → scroll to **Your feedback** → rate it → submit.
6. **Settings → Developer tools → Open Admin Dashboard**:
   - Overview → stat cards update
   - Incidents → filterable table (click a row → detail)
   - Analytics → severity breakdown + 7-day trend
   - Feedback → your rating appears
7. **Map** → see the heat map + safe zones → tap the **shield icon** → **Safe Zones** → add a new zone (tap the map to place, drag the radius slider).

---

## 🛠️ Tech stack

| Layer | Choice |
|---|---|
| Mobile + Admin UI | Flutter (Dart), Flutter Web for admin |
| State & navigation | Riverpod 2.x, `go_router` |
| Design & animation | `google_fonts`, `flutter_animate`, `CustomPainter` |
| Charts & maps | `flutter_map`, `latlong2`, custom `CustomPainter` charts |
| (Planned) Networking | `dio`, `web_socket_channel` |
| (Planned) Sensors | `sensors_plus`, `geolocator`, `record`, `camera`, `flutter_blue_plus`, `permission_handler`, `connectivity_plus` |
| (Planned) Background | `flutter_background_service`, `flutter_local_notifications` |
| (Planned) Storage | `drift`, `flutter_secure_storage` |

---

## ✅ Status — what's real vs. simulated

| Feature | Real | Simulated | Notes |
|---|---|---|---|
| Risk fusion (Smart Safety Brain) | ✅ | | Fully functional weighted model |
| Risk gauge, timeline, SOS flow | ✅ | | End-to-end |
| Incident history + rating | ✅ | | Persists in-session, feeds Admin |
| Heat map grid + decay | ✅ | | Computed from mock incidents |
| Safe Zones + geofencing UI | ✅ | | Shared with Map |
| Admin Dashboard | ✅ | | Driven by real providers |
| Sensors (voice, movement, HR) | | ✅ | Simulator provides values |
| Alerts (SMS, push, calls) | | ✅ | UI shows the flow |
| Evidence (audio/video recording) | | ✅ | Timeline step only |
| Offline mode | | ✅ | Toggle only |
| Backend / ML inference | | ✅ | To be replaced by Python services |

---

## ⚠️ Known limitations

These are documented limitations of Flutter for this project (from the project report):

1. **Always-on background sensing** — Android and OEM battery restrictions limit continuous monitoring. This is a platform constraint, not a Flutter issue.
2. **Smartwatch / Bluetooth** — Flutter can only read watches exposing the standard BLE heart-rate service.
3. **SMS fallback** — Flutter's SMS support is weak, Android-only, and Play Store restricts SMS-sending apps. Offline communication will need a native plugin or a dedicated module.
4. **Heat map** — Built from scratch with grid cells on `flutter_map`; no ready-made solution.
5. **Dart learning curve** — The frontend is in Dart while the backend/ML team works in Python.

---

## 🗺️ What's planned next

- **Auth** (login / register / token) — mentioned in the project brief.
- **Backend integration** — HTTP via `dio`, live updates via `web_socket_channel`.
- **ML modules** — replace the simulated detection with real voice/movement/HR models.
- **Offline storage** — `drift` + `flutter_secure_storage`, with sync-on-reconnect.
- **Real sensors** — `sensors_plus`, `geolocator`, `record`, `flutter_blue_plus`.
- **Push notifications** — Firebase Cloud Messaging (optional).

---

## 📊 SDG mapping

| SDG | Target | Contribution |
|---|---|---|
| **SDG 5** — Gender Equality | 5.2 — Eliminate violence against women | Continuous risk assessment; automatic emergency response |
| **SDG 11** — Sustainable Cities | 11.7 — Safe and accessible public spaces | Dynamic heat map of area risk |
| **SDG 9** — Industry, Innovation | 9.5 — Enhance technological capabilities | AI/ML, multimodal sensor fusion, secure incident records |

---

## 👥 Team

| Roll No. | Name | Contact |
|---|---|---|
| 12413327 | Suyog Narendra Marathe | suyog.marathe241@vit.edu |
| 12410426 | Ankita Vikas Masal | ankita.masal24@vit.edu |
| 12413160 | Samiksha Ganesh Mittlewad | samiksha.mittlewad24@vit.edu |
| 12414590 | Ayush Satish Morwal | ayush.morwal24@vit.edu |

**Guide:** Prof. Sonali Deshmukh · sonali.deshmukh1@vit.edu

---

## 📄 License & usage

This project is developed as part of an academic requirement at **Vishwakarma Institute of Technology, Pune**. Not for commercial use without permission.

---

## 📝 Changelog

- **v0.1.0-frontend** — All synopsis phases demonstrable in the frontend:
  - Simulator with Smart Safety Brain fusion
  - Home risk gauge driven by Simulator
  - Emergency flow with incident history + rating
  - Admin Dashboard (overview, incidents, analytics, areas, feedback)
  - Safe Zones + heat map
  - Settings with developer tools