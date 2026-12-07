# RakshaChetna Android API integration

The backend adds personal incident history and synchronization. Keep Supabase Auth and the existing profile, trusted contacts, and safety preference flows. Keep sensor processing, YAMNet, Vosk, movement detection, Smart Safety Brain, risk fusion, and local SOS actions on Android. Local emergency actions must run independently of the queue, sign-in, network, and server responses.

## Connection and authentication

Use the backend's HTTPS base URL for hosted builds. Requests below are relative to `/api/v1`. Add `Authorization: Bearer <Supabase user access token>` to protected routes and `Content-Type: application/json` to JSON writes. Supabase refresh tokens stay on Android. Use the verified UUID from `GET /auth/me` to associate local queue items with the active account. Disable HTTP body and authorization logging.

For a physical phone on Windows, use a debug build with USB debugging and a trusted USB connection. In PowerShell at the backend repository root:

```powershell
adb devices
adb reverse tcp:8000 tcp:8000
$runtimeFile = Join-Path $env:LOCALAPPDATA 'RakshaChetna/backend-connections/runtime.env'
.\.venv\Scripts\python.exe -m uvicorn app.main:app --env-file $runtimeFile --host 127.0.0.1 --port 8000 --no-access-log
```

Point the debug app to `http://127.0.0.1:8000/api/v1`. If needed, Android Studio should allow cleartext only for loopback and only in debug builds. Do not allow it globally or in release builds. The migration target needs revision `0002_incident_storage` before incident access. For Wi-Fi testing use a trusted HTTPS endpoint and never send real bearer tokens over plain LAN HTTP. Remove the tunnel with `adb reverse --remove tcp:8000`.

## REST contracts

OpenAPI at `/openapi.json` describes the exact schemas. UUIDs are strings. Datetimes carry a timezone offset and are returned in ISO 8601. All incident routes require a verified user. Cross-user resource lookup returns 404.

| Method and path | Request | Successful response |
| --- | --- | --- |
| GET `/health`, `/health/db` | No body or token | 200 `{"status":"ok"}`. DB health is a connectivity probe. |
| GET `/auth/me` | Token | 200 `{"user_id":"UUID"}`. |
| POST `/incidents` | Incident create body below | 201 created, 200 identical replay. Incident object. |
| GET `/incidents` | `limit=25&cursor=UUID` | 200 paginated incidents, newest by device occurrence time first. |
| GET `/incidents/{incident_id}` | Token | 200 incident object. |
| PATCH `/incidents/{incident_id}` | `{"status":"resolved"}` or `{"status":"open"}` | 200 updated incident. |
| DELETE `/incidents/{incident_id}` | Token | 204 without body. Hides incident and child records and clears its raw location and summary. Repeating returns 204. |
| GET `/incidents/report` | Optional `days`, 1?90, default 30 | 200 `{"days":30,"total":0,"by_kind":{},"by_risk":{}}` when empty. Counts your active incidents only. |
| GET `/incidents/heat-map` | Optional `days`, 1?90, default 30 | 200 `{"days":30,"cell_degrees":0.1,"minimum_count":3,"cells":[],"truncated":false}` when empty. |
| POST `/incidents/{incident_id}/evidence` | Evidence metadata below | 201 or 200 on identical replay. Evidence object. |
| GET `/incidents/{incident_id}/evidence` | `limit` and optional `cursor` | 200 paginated evidence. |
| DELETE `/incidents/{incident_id}/evidence/{evidence_id}` | Token | 204. Hides the evidence entry. Repeating returns 204 while the incident is active. |
| POST `/incidents/{incident_id}/alerts` | `{"id":"UUID","channel":"sms"}` | 201 or 200 on identical replay. Alert object. Incident kind must be `sos`. |
| GET `/incidents/{incident_id}/alerts` | `limit` and optional `cursor` | 200 paginated alert records. |

### Incident body

```json
{
  "id": "0eb55d06-f2dd-4ca3-a3a3-8a93039464ab",
  "kind": "incident",
  "occurred_at": "<ISO-8601 datetime with timezone>",
  "risk_level": "unknown",
  "latitude": null,
  "longitude": null,
  "detection_summary": null
}
```

`id` is generated once on-device. Use `kind: "sos"` to record an SOS. `risk_level` is `unknown`, `low`, `medium`, `high`, or `critical` and reflects the device's assessment. Coordinates are both absent/null or both present, finite, and within latitude ?90 and longitude ?180. Share location only when the user permits it. Timestamp bounds are 2000-01-01 UTC through five minutes ahead of server time. An optional summary is 1?500 characters after trimming. Send a short description and omit transcribed speech, raw sensor streams, contact details, and other unnecessary personal data. The response adds `received_at` and `status`, initially `open`. The authenticated subject supplies ownership.

### Evidence and alerts

Evidence accepts `id`, `media_type`, `size_bytes`, `sha256`, and `captured_at`. Supported media types are `audio/wav`, `audio/mp4`, `image/jpeg`, `image/png`, and `video/mp4`. Size is an integer from 1 to 104857600; SHA-256 is 64 lowercase hexadecimal characters. The response adds `incident_id`. This is client-reported metadata. Keep files on the device. There is no file upload, media URL, or server verification of file contents.

An alert accepts a distinct durable `id` and `channel` of `sms`, `call`, or `push`. The response also contains `incident_id`, `recorded_at`, and `delivery_status: "not_sent"`. This records coordination intent. No backend provider sends an alert, verifies a delivery, or retrieves recipient contact data. Never use a 2xx response to display ?message sent? or to delay Android's local emergency action.

### Pagination and maps

Lists return `{"items":[...],"next_cursor":null}`. Send the returned `next_cursor` on the next request until null. The default page size is 25 and the maximum is 100. Incident history sorts by occurrence time then ID descending; child lists sort by ID ascending.

Heat maps show coarse 0.1-degree cells for **your own recorded high and critical incidents** with coordinates. Each returned cell has `latitude_floor`, `longitude_floor`, and `count`. Cells with fewer than three records are suppressed, and at most 200 cells are returned. An empty map means nothing met the reporting criteria. This is private historical data. Avoid labels suggesting community risk, predicted threats, or ?safe? areas.

## Offline queue and errors

Persist writes per authenticated account in local storage. Generate UUIDs once, store payloads unchanged, and send parents before child records. Use network-aware background work. Confirm a creation on 200 or 201 and a deletion on 204. Use exponential backoff with jitter for connection errors, timeouts, and 5xx responses. On HTTP 429 honor `Retry-After`. When a token expires, refresh it via Supabase once and retry only under the same account. Never replay one account's queue using another account's token.

| Status | Handling |
| --- | --- |
| 400 | Invalid history cursor. Restart pagination. |
| 401 | Refresh via Supabase or require sign-in. |
| 404 | Resource absent or inaccessible. Check account and parent ID. |
| 409 | ID already belongs to different content or alerts were requested for a non-SOS incident. Surface for review without automatic retries. |
| 410 | The same item was deleted. Do not recreate it with that ID. |
| 413 | JSON body exceeded 16 KiB. |
| 422 | Invalid request. Correct input locally. |
| 429 | Honor `Retry-After` before retrying. |
| 503 | Auth or storage temporarily unavailable. Back off and retry. |

Errors use `{"detail":"..."}`. Role/hardware retry must not duplicate local SMS/calls. Delete tombstones preserve duplicate detection and may retain IDs, timestamps, hashes, and child metadata. The per-process rate limit is 120 authenticated incident requests per minute.

## Phone acceptance

Before modifying Android, run this read-only smoke check from a private PowerShell terminal. It prompts for the authorized account and prints only HTTP statuses, the verified algorithm, and a UUID match result.

```powershell
$runtimeFile = Join-Path $env:LOCALAPPDATA 'RakshaChetna/backend-connections/runtime.env'
.\.venv\Scripts\python.exe -m dotenv -f $runtimeFile run -- .\.venv\Scripts\python.exe -m scripts.verify_live_auth --incident-read
```

In Android Studio, integrate against OpenAPI and the contracts above. On a physical phone verify: local SOS with airplane mode on; queued incident survives process restart; reconnection sends one record despite a repeated request; identical replays return 200; invalid payload and expired token handling; and sign-out prevents syncing the old account's queue. Use an authorized test account and synthetic test content. Keep existing profile, contacts, and safety preference reads working through their current path.
