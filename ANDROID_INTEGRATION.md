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

## Collective workflows (revision 0003)

All paths below are relative to `/api/v1` and require a Supabase user access token. JSON inputs reject unknown keys. List endpoints shown with offset take `limit` (default 25, max 100) and `offset` (default 0, max 10000). Errors use the existing `detail` response. HTTP 403 means missing privileges or verification, 404 means inaccessible or absent, 409 means conflict or invalid transition, 422 means invalid input, 429 means rate limited, and 503 means unavailable.

The new routes become available after the hosted 0003 rollout described in [DEPLOYMENT.md](DEPLOYMENT.md#collective-workflow-rollout-0003). Keep the current release base URL and send `Authorization: Bearer <Supabase user access token>`. Unless an endpoint documents another status, success is HTTP 200. Collective list routes return a JSON array. Use offset parameters only on routes that list them.

### Profile and verification

- **GET /profile** returns `full_name`, `photo_ref`, `birth_date`, `address`, `locality`, `emergency_info`, `monitoring_enabled`, `share_location_on_sos`, `allow_community_contribution`, and `account`. Optional profile fields can be null. `account` is the verification payload below.
- **PATCH /profile** takes any subset of those editable profile fields and returns the updated profile. Omitted fields remain untouched. Null clears a field. `birth_date` is ISO YYYY-MM-DD. `photo_ref` is an opaque reference, never an upload or a server-fetched URL. Account identity and verified flags are read-only. The first profile write seeds available legacy name and SOS preference through the user's existing Supabase RLS access. The older Android tables and trusted contacts keep their current behavior. When moving to the new profile screen, use the new profile preferences there. This API does not bidirectionally synchronize legacy edits.
- **GET /auth/verification** returns `{user_id,email,phone,email_verified,phone_verified}` from Supabase Auth. Email and phone may be null. If Auth is unavailable or the backend publishable key is missing, the endpoint returns 503. The existing `/auth/me` contract is unchanged.
- Use your installed Supabase Kotlin SDK for email signup confirmation, updating email/phone on the existing identity, resending the matching pending confirmation, phone change OTP verification, and password recovery. For an existing account use **phone change**, not a fresh phone signup. Start password recovery with `resetPasswordForEmail`, consume the approved recovery callback, then call `updateUser` with the new password. Refresh verification status afterward. Show provider errors without suggesting that a successful send request proves delivery. [Kotlin OTP verification](https://supabase.com/docs/reference/kotlin/v4/auth-verifyotp) ? [Kotlin password recovery](https://supabase.com/docs/reference/kotlin/v4/auth-resetpasswordforemail) ? [Kotlin resend](https://supabase.com/docs/reference/kotlin/auth-resend)

### Roles and responder workspaces

| Method and path | Input | Response |
| --- | --- | --- |
| GET `/roles/me` | ? | `{roles,permissions}`. Every existing authenticated account receives USER capabilities. |
| POST `/roles/applications` | `{role,display_name,locality,organization?}`. Role is VOLUNTEER, ORGANIZATION or OFFICIAL_RESPONDER. Organization name is required for the latter two. | 201 application. Existing role application returns 409. |
| GET `/roles/applications` | ? | The user's applications. |
| PATCH `/roles/{role}/availability` | `{available:true}` or false | Updated approved application. |
| GET `/admin/role-applications` | `status=pending`, limit, offset | Admin-only review queue. |
| PATCH `/admin/role-applications/{owner_id}/{role}` | `{status:"approved"}`, `rejected` or `suspended` | Updated application. Suspending or rejecting a previously approved role revokes capabilities. Review records an audit event and resets availability. |

Application fields include `owner_id,role,display_name,locality,organization,status,available,contact,submitted_at`. `contact` is populated from verified Auth fields when available at submission. Only the applicant and authorized admins can see it. Approval is a separate admin decision. Check server permissions even when Android hides an entire workspace. ADMIN comes from the server-side verified-UUID allowlist. There is no public ADMIN application or assignment endpoint. Self-review is denied.

Application status values are `pending`, `approved`, `rejected`, and `suspended`. The admin queue accepts any of these status values. `/roles/me` always includes `USER` and the permissions `profile:own`, `incidents:own`, `assistance:request`, and `community:read`. Approved roles add `assistance:respond` and `responder:availability`. The allowlist adds `ADMIN` and `roles:review`, `community:moderate`, and `community:ingest`. Admin status alone does not confer responder permissions.

### Local assistance inbox

| Method and path | Input | Response |
| --- | --- | --- |
| POST `/assistance/requests` | `{id,locality,incident_id?,location_consent?,latitude?,longitude?}` | 201 created or 200 identical replay. Persist the device UUID for retries. An optional incident must be the caller's SOS. |
| GET `/assistance/requests` | limit, offset | Requests owned by the caller or assigned to their approved role. |
| GET `/assistance/inbox` | limit, offset | Open requests that match approved, available responder roles and the same normalized locality. Declined items are hidden. |
| GET `/assistance/requests/{id}` | ? | Request visible to the owner, eligible responder or active assignee. |
| POST `/assistance/requests/{id}/actions` | `{action,role?}`. Action is `accept`, `decline`, `cancel`, or `complete`. | Updated request. An approved available responder may accept or decline. The owner may cancel. The owner or approved assignee may complete. |
| GET `/assistance/requests/{id}/location` | ? | `{latitude,longitude,access_expires_at}` only for the approved assignee of a still-accepted, unexpired request with consent. Otherwise 404. |
| DELETE `/assistance/requests/{id}/location` | ? | 204 revokes shared location and removes stored coordinates. Owner only. |

Request fields are `id,incident_id,locality,status,created_at,expires_at,responder_name,responder_role,delivery_status`. Responders do not receive the private incident ID, requester identity, contact data, or coordinates in the inbox. `location_consent=true` requires both coordinates, and both are otherwise forbidden. Requests expire after 30 minutes. Expiration is derived from timestamps and ends access without a background worker. The first successful concurrent acceptance assigns one responder. Retrying accept by that responder returns the existing acknowledgement. Rate limit is three new requests per ten minutes per account in addition to the shared authenticated quota. Reusing an ID with different data conflicts. A locality match is a self-reported coverage label, so keep locality names consistent in the UI.

Assistance status values are `open`, `accepted`, `cancelled`, `completed`, and `expired`. The inbox returns HTTP 403 for users with no approved responder role. An approved responder who is unavailable or has no matching requests can receive an empty array.

`delivery_status:"inbox_only"` means the server saved an inbox request. An accepted status is an acknowledgement from the assigned responder. Neither indicates that an external notification, police service, or emergency dispatcher received anything. Keep calling, local SOS, and local evidence independent. The optional Firebase integration is described below.

### Community observed-risk map

| Method and path | Input | Response |
| --- | --- | --- |
| POST `/community/reports` | `{id,latitude,longitude,severity,occurred_at}`. Severity integer 1?3. Verified email or phone required. An explicit community-contribution opt-out blocks submission. | 201 pending report or 200 identical replay. |
| GET `/community/reports` | limit, offset | Own reports with `id,lat_cell,lon_cell,severity,occurred_at,state,source,provenance`. |
| GET `/admin/community/reports` | limit, offset | Admin-only pending moderation queue. |
| PATCH `/admin/community/reports/{report_id}` | `{state:"approved"}` or `rejected` | Moderated report. Self-review forbidden. |
| POST `/admin/community/import` | Contribution fields plus HTTPS `provenance` | Pending `public_dataset` entry. Use only licensed, verified data with a stable source-record-derived UUID. A second admin reviews it. |
| GET `/community/heat-map` | ? | `{coverage,bounds,cell_degrees,window_days,as_of,status,cells}`. Bounds are south, west, north, east. |
| GET `/community/area-risk` | `latitude`, `longitude` | One cell or an explicit `insufficient_data` cell. Outside coverage returns 422. |

Show only coarse overlays, never markers. Each cell contains `latitude_floor,longitude_floor,observed_risk,confidence,freshness,sources`. The 0.01-degree pilot grid covers an approximate Bibvewadi envelope. It is not an official boundary. Reviews publish after the next UTC day boundary and the lookback is 90 days. The map suppresses source groups below five qualifying contributors or imported observations per cell. Community accounts contribute at most one weighted observation per cell. Severity and frequency raise the score, and older observations have lower weights. Confidence and freshness are coarse categories. The map exposes no precise coordinates, report IDs, identities, or exact counts. Missing reports mean insufficient data. Never mark the area safe or trigger an emergency using this signal alone.

Map status values are `observations_available` and `insufficient_data`. For a cell, `observed_risk` is `elevated`, `high`, or `insufficient_data`. `confidence` is `limited`, `moderate`, or `insufficient_data`. `freshness` is `recent`, `older`, or `insufficient_data`. `as_of` is an ISO date in UTC. A contributions list has state `pending`, `approved`, or `rejected` per item and source `community` or `public_dataset`. Its integer cell indices are in hundredths of a degree. Send timestamps with an explicit offset or Z. Use the same client-generated UUID and unchanged body when retrying an uncertain POST.

### Evidence extension

Existing evidence requests and retries still work. Optionally add `recording_origin` (`manual` or `automatic`), `duration_ms` (1?86400000), and `activation_reason` (1?160 characters). Existing capture time remains `captured_at`. Responses include the optional metadata. Deletion remains a tombstone that prevents replay from recreating the item. No raw media leaves Android through these endpoints.

### Phase 1 map presentation and infrastructure

The community heat-map cells and area-risk response retain their existing fields. Each cell also has `geometry` (GeoJSON Polygon in longitude, latitude order), `observation_count_band` (`threshold_met` or `undisclosed`), `explanation`, and `contextual_only: true`. Render high as red, elevated as orange, and insufficient data as grey. There is no lower-concern category in this revision. The overview returns eligible cells only. An absent cell is unassessed. Area risk cannot independently start recording, SOS, or escalate an on-device risk tier.

`GET /community/infrastructure` requires the same bearer token. It returns `status` and `features`. An available snapshot also includes `bounds`, `source`, `source_as_of`, `retrieved_at`, `attribution`, and `license_url`. Features contain `osm_id`, `kind`, `latitude`, and `longitude`. Roads are representative points. Display attribution and keep this overlay separate from reported risk. An unavailable or empty layer does not imply that facilities or street lighting are absent.

For a local UI preview, run `python -m scripts.demo_community_map` and render the output only in a debug fixture view marked **Synthetic UI demonstration only**. The fixture is not a hosted response and must never enter on-device risk assessment.

### Phase 1 report submission

`POST /community/reports` also accepts `category` and `description`. Categories are `harassment`, `stalking`, `threatening_behaviour`, `poor_lighting`, `unsafe_pedestrian_infrastructure`, and `other`. Description is optional, 1?500 characters. Ask users to omit names and identifying details. Owner and moderator responses include the category and description. The heat map exposes neither.

For an opt-in observation from incident history, show a separate confirmation UI. Send a new stable report UUID, the user-reviewed coarse-map location input, timestamp, severity and category, plus `private_incident_id` and `incident_share_consent: true`. Leave description out. No private coordinates, transcript, media, or summary are copied by the backend. The private incident must be owned by the caller and active when first submitting. A second report for the same private incident returns 409. Never queue this action automatically for an SOS. Keep the local safety features independently operational.

The infrastructure endpoint can return `pedestrian` features as representative points for ways. A snapshot from the OSM map API has `source_as_of: null` and a `retrieved_at` timestamp. Treat missing features as unmapped or unobserved.

For direct reports, omit `private_incident_id` and `incident_share_consent`. A fresh submission returns 201 and starts pending. Replaying the same report UUID and unchanged content returns 200. Conflicting reuse or a second submission for the same incident returns 409. The caller must have a verified contact and must not have opted out of community contributions. An invalid consent combination returns 422. A missing or inaccessible incident returns 404. The report response never exposes the incident reference or deduplication key. Approve or reject from the existing admin moderation endpoint.

Infrastructure uses `street_light`, `police`, `hospital`, `road`, and `pedestrian` feature kinds. A source category with no entries is valid. The `bounds` array is south, west, north, east. `source_endpoints`, when returned, identifies the services used to build the snapshot.

### Firebase assistance push

Use the same Supabase bearer authorization as for assistance. Generate and persist an installation UUID for this app installation.

| Endpoint | Request | Result |
| --- | --- | --- |
| PUT /devices/{installation_id}/push-token | JSON body `{"token":"<FCM token>","binding_id":"<UUID>","platform":"android"}` | 204 with a renewed 24-hour lease. 403 without an approved responder role. 409 on a binding UUID collision or installation quota. |
| DELETE /devices/{installation_id}/push-token | No body | 204. Deletes the caller's binding if present. |

Register after notification opt-in and responder approval. Renew within 24 hours and update on token refresh. Generate a fresh binding UUID for each new account binding and keep the same UUID on renewal and retry. Registration atomically replaces the previous binding for the installation or token. On sign-out, unregister before clearing the session when online. DELETE remains allowed after responder approval is revoked and only removes the caller's binding. Suppress notifications locally immediately on sign-out, including offline. Keep tokens out of logs.

FCM sends exactly three data-only string fields, `type=assistance_request`, `request_id=<UUID>`, and `binding_id=<UUID>`. Drop messages that do not match the current locally active binding. TTL is capped at 60 seconds and the remaining request or lease lifetime. Share request UUID deduplication with inbox refresh and use generic notification text. On tap, fetch the assistance request using the active bearer token before showing details. Use the inbox when notification permission or Firebase delivery is unavailable.

Owner detail GET /assistance/requests/{request_id} adds push_status. provider_accepted means Firebase accepted at least one send. no_provider_acceptance means none has been recorded and may include pending or disabled delivery. A null value means push status was not provided for that view. delivery_status remains inbox_only for compatibility. There is no confirmed device delivery or emergency dispatch acknowledgement.
