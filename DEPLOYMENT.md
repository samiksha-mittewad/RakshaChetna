# Free academic deployment preparation

## Hosted verification

The deployed service origin is `https://rakshachetna-backend.onrender.com`. Use **`https://rakshachetna-backend.onrender.com/api/v1`** as the Android release API base.

On 2026-12-07, public HTTPS checks returned HTTP 200 with `{"status":"ok"}` for both `/api/v1/health` and `/api/v1/health/db`. Identity, incident history, report, and heat-map endpoints returned HTTP 401 without credentials. Identity also returned HTTP 401 with an invalid bearer token. The initial Render database-readiness failure was resolved by correcting `RAKSHA_RUNTIME_DATABASE_URL` to use the restricted runtime connection and redeploying, as reported by the project owner and confirmed by the subsequent readiness check. The project owner confirmed the authorized hosted read-only smoke test passed. Supabase sign-in succeeded, the token was verified with ES256, and the identity endpoint returned HTTP 200 with the expected user UUID. Incident history, report, and heat-map reads also returned HTTP 200. The owner confirmed all 13 Android physical-device acceptance tests passed, including offline SOS synchronization without duplicates, evidence metadata attachment, and account isolation. These previously verified results are recorded for the development checkpoint.

Render Free may spin down after 15 minutes without inbound traffic. Waking the service can take about a minute, and its local filesystem is ephemeral. Android should keep queued sync items and retry cold-start failures with backoff. Local safety and emergency actions must remain available offline. Backend alerts record intent as `not_sent`; evidence is metadata only. The existing client-to-pooler TLS setup verifies the certificate and hostname. The last inspection reported no TLS on the pooler-to-database leg, which remains outside this verification. [Render Free limits](https://render.com/docs/free)

Use a Render Free Docker web service for the academic demonstration, connected to the existing Supabase PostgreSQL and Auth project. Free services sleep after inactivity, can have cold starts, and have an ephemeral filesystem. Local Android safety must work independently of this backend. Keep credential files out of the image. [Render Free web service limits](https://render.com/docs/free)

## Prepare the target

1. The approved `0002_incident_storage` revision is already applied on the existing project. Use only the migrator credential for future approved migrations. Verify `alembic current` shows `0002_incident_storage`, run `alembic check`, and verify the restricted runtime can use the incident tables. Do not run Alembic in the web startup command.
2. Use the existing Supabase Session pooler endpoint. The service connects through Psycopg with CA and hostname verification. Keep the backend schema out of PostgREST's exposed schemas. The hosted database previously reported an unencrypted pooler-to-database leg. Review this separately before use outside the academic prototype.
3. Once authorized to deploy, push the reviewed branch yourself, create a Docker web service from that branch, choose **Free**, and disable automatic deployment until ready. The Docker image starts one Uvicorn process as a non-root user using Render's `PORT`. Configure the service health check path as `/api/v1/health`. Probe `/api/v1/health/db` and a protected incident request before directing Android traffic to the service.

## Render environment

| Variable | Setting |
| --- | --- |
| `RAKSHA_ENVIRONMENT` | `production` |
| `RAKSHA_LOG_LEVEL` | `INFO` |
| `RAKSHA_RUNTIME_DATABASE_URL` | Restricted runtime URL using `raksha_runtime.<project-ref>` on the Session pooler. Inject as a secret. |
| `RAKSHA_DATABASE_SSL_ROOT_CERT` | `/etc/secrets/supabase-root.crt`. Create the named Render Secret File with the trusted Supabase CA contents. |
| `RAKSHA_SUPABASE_URL` | Existing project HTTPS origin. |
| `RAKSHA_JWT_ISSUER` | Exact issuer, usually origin plus `/auth/v1` without a trailing slash. |
| `RAKSHA_JWT_AUDIENCE` | `authenticated` |
| `RAKSHA_CORS_ORIGINS` | `[]` for native Android. Supply explicit HTTPS browser origins only if needed. |

Keep `RAKSHA_DATABASE_URL`, `DATABASE_URL`, and `RAKSHA_MIGRATION_DATABASE_URL` out of the web service. ES256 identity verification uses JWKS. The collective workflow release also requires the publishable key for authoritative account and legacy-profile reads. Keep one worker for the bounded per-process limiter. Use the host's HTTPS URL in release builds and treat server cold-start failures as retryable queue delays.

To build locally, run `docker build -t rakshachetna-backend:local .`. Run the image locally with only runtime settings, the CA mounted read-only, and port 8000 bound to loopback. Disable request body and token logging in every client. No external deployment is performed by this repository.

## GitHub and Render Dashboard handoff

1. On Windows, review `git status --short`, stage only reviewed backend files, and inspect `git diff --cached --name-status` before committing and pushing `backend` yourself. Keep `.env`, all private dotenv files, certificates, backups, keys, and editor-local settings out of the commit.
2. Switch to a browser. In Render choose **New > Web Service**, connect the existing GitHub repository, and select branch **backend**. Set language to **Docker**, Dockerfile path to `./Dockerfile`, root directory to the repository root, and instance type to **Free**. Leave Docker Command and Pre-Deploy Command blank, set Auto-Deploy to **Off**, and set Health Check Path to `/api/v1/health`. Docker starts Uvicorn using Render's `PORT` with access logging disabled.
3. Set the variables in the table above. Copy only the runtime URL value from `%LOCALAPPDATA%/RakshaChetna/backend-connections/runtime.env` into the Render secret field. Copy the configured Supabase CA PEM into the Render Secret File named `supabase-root.crt`. Use the existing project's URL, JWT issuer and audience from local settings. Keep the admin and migration URLs out of Render. Production startup rejects those variables and requires the runtime URL, CA path, and Auth settings.
4. Deploy and copy the assigned HTTPS service origin from the dashboard. Share only that public URL. The app expects `https://<assigned-service>.onrender.com/api/v1` as its release API base.

## Public HTTPS verification

Run the private smoke helper from the repository root after Render reports the service live. Substitute the actual dashboard URL. The first command needs no account credentials. The second uses hidden prompts and prints statuses and a UUID-match result without displaying records or credentials.

```powershell
$BackendOrigin = 'https://rakshachetna-backend.onrender.com'
.\.venv\Scripts\python.exe -m scripts.verify_live_auth --backend-url $BackendOrigin --checks-only
.\.venv\Scripts\python.exe -m scripts.verify_live_auth --backend-url $BackendOrigin --incident-read
```

Expect HTTP 200 from both health routes, HTTP 401 for missing and invalid credentials, and HTTP 200 for the authorized identity, incident history, report and heat-map reads. After those pass, switch to Android Studio, update the release API base, rebuild and sign the APK, then switch to the phone to verify release sync without USB.

## Collective workflow rollout (0003)

On 2026-12-11, a read-only hosted check found `0002_incident_storage` with none of the seven new workflow tables or three evidence columns. The restricted runtime login passed the TLS and privilege check and lacked permanent CREATE and access to the Alembic version table.

The reviewed SQL adds seven tables and 17 RLS policies in `raksha_backend`, three nullable evidence fields and a check constraint that accepts existing rows. It updates the Alembic version row. Runtime grants and PUBLIC EXECUTE revokes target newly created objects. Existing incident and evidence rows, Android-facing tables, Auth, and existing PUBLIC grants are preserved. The evidence alteration and incident foreign key can take locks. Use a low-traffic window and stop if any command fails.

RLS uses the verified UUID and server-derived admin flag in transaction-local PostgreSQL settings. Keep the runtime credential server-only because a direct holder can set those settings. Runtime audit access is insert-only. The aggregate function uses a fixed search path and is executable by the runtime and its owner. Keep `raksha_backend` out of PostgREST's exposed schemas.

### Ordered rollout

1. Confirm the recovery point is recent enough and review the revision and generated SQL below.
2. Switch to a browser. In the existing Render service set **Auto-Deploy** to **Off** before pushing. In the existing Supabase project, open **Authentication > Users**, locate your existing account by the email or phone you know, and copy its **User UID** directly into the private Render configuration when ready. Use JSON such as `["<existing-user-uuid>"]`. Keep the UUID out of chat and Git. A second administrator is needed to review an administrator's own submission. Review the Auth dependencies below without changing existing Auth settings for this rollout.
3. Return to PowerShell. Confirm the branch and pending files, then stage only the reviewed checkpoint. Inspect the staged patch before committing and pushing manually.

```powershell
git branch --show-current
git status --short
git add -- .env.example ANDROID_INTEGRATION.md DEPLOYMENT.md DEVELOPMENT_CHECKLIST.md README.md app/api/incident_dependencies.py app/api/privacy.py app/api/v1/assistance.py app/api/v1/community.py app/api/v1/profiles.py app/api/v1/roles.py app/core/config.py app/main.py app/models/community.py app/models/incident.py app/schemas/community.py app/schemas/incident.py app/services/incidents.py app/services/supabase_auth.py migrations/env.py migrations/versions/0003_community_workflows.py scripts/verify_live_auth.py tests/test_community_workflows.py tests/test_health.py tests/test_incident_api.py
git diff --cached --name-status
git diff --cached --check
git diff --cached
git commit -m "Prepare collective backend workflows and hosted rollout"
git push origin backend
```

4. Run the read-only revision check again. After explicit approval, apply only `0003_community_workflows` and verify the revision and schema using the commands below.
5. Switch to the browser and open the existing Render service. Keep **Docker**, **Free**, the restricted runtime URL and CA secret, health-check path `/api/v1/health`, and Auto-Deploy off. Leave Docker Command and Pre-Deploy Command blank. Add the two new Render variables below. Deploy the reviewed commit only after migration verification and authorization.
6. Return to a private PowerShell terminal and run the read-only hosted smoke commands below. After they pass, switch to Android Studio and then to the phone to verify the new screens using [the Android integration guide](ANDROID_INTEGRATION.md).

### Migration commands

Generate offline SQL with a placeholder URL. This uses Alembic offline mode without a database connection.

```powershell
$python = '.\.venv\Scripts\python.exe'
$previous = $env:RAKSHA_MIGRATION_DATABASE_URL
try {
    $env:RAKSHA_MIGRATION_DATABASE_URL = 'postgresql+psycopg://raksha_migrator@localhost/postgres'
    & $python -m alembic upgrade 0002_incident_storage:0003_community_workflows --sql |
        Set-Content -Encoding utf8 .venv/0002-to-0003.review.sql
    if ($LASTEXITCODE -ne 0) { throw 'Offline SQL generation failed' }
} finally {
    $env:RAKSHA_MIGRATION_DATABASE_URL = $previous
}
```

Use the existing private migrator dotenv file and existing trusted CA path. Alembic checks the restricted schema owner and the connection factory enforces certificate and hostname verification. Stop if the first command does not return `0002_incident_storage`.

```powershell
$migrationFile = Join-Path $env:LOCALAPPDATA 'RakshaChetna/backend-connections/migration.env'
$python = '.\.venv\Scripts\python.exe'
& $python -m dotenv -f $migrationFile run -- $python -m alembic current
# Only after explicit approval and the backup/preflight review:
& $python -m dotenv -f $migrationFile run -- $python -m alembic upgrade 0003_community_workflows
if ($LASTEXITCODE -ne 0) { throw 'Migration failed' }
& $python -m dotenv -f $migrationFile run -- $python -m alembic current
if ($LASTEXITCODE -ne 0) { throw 'Revision verification failed' }
& $python -m dotenv -f $migrationFile run -- $python -m alembic check
if ($LASTEXITCODE -ne 0) { throw 'Migration drift check failed' }
```

Confirm `0003_community_workflows (head)` and no new Alembic operations before deploying. A code deployment issue can be handled by redeploying the prior Render image with approval. A database downgrade discards the new workflow records and evidence fields and requires separate approval and a verified recovery point.

Additional Render settings for this batch:

| Key | Value |
| --- | --- |
| `RAKSHA_SUPABASE_PUBLISHABLE_KEY` | Copy the existing project's `sb_publishable_` key from **Project Settings > API Keys** into the existing Render service. Authoritative account and legacy-profile reads need it. Keep Supabase secret keys and service-role keys out of Render. |
| `RAKSHA_ADMIN_USER_IDS` | JSON array of explicitly trusted existing Supabase user UUIDs. Default `[]` disables admin operations. Bootstrap out of band by confirming the intended account in Auth Users, then entering its UUID privately in Render. Admin approval and public-data import still require a second admin for self-submitted items. |
| `RAKSHA_COMMUNITY_COVERAGE_NAME` | Optional label, default `Bibvewadi pilot`. |
| `RAKSHA_COMMUNITY_BOUNDS` | Optional JSON `[south,west,north,east]`, default `[18.45,73.84,18.49,73.89]`. Align to 0.01 degrees. The default is a provisional pilot envelope. |

In the existing Supabase Dashboard, review **Authentication > Providers**. Keep current accounts and provider settings. For new email confirmation, enable the Email provider and confirm-email flow after rollout review. In **Authentication > URL Configuration**, allowlist the exact Android callback for verification and recovery. Review the **Email Templates** for sign-up and recovery links. Configure custom SMTP in **Authentication > SMTP Settings** if mail must go to users outside the project team. For phone change and OTP, enable the Phone provider and its verification flow, configure an available supported SMS provider or Send SMS hook, and review OTP and Auth rate limits. Real SMS requires provider credentials and may incur fees. No provider was purchased or configured here. Run real authorized email and phone delivery tests before publishing those capabilities. [SMTP restrictions](https://supabase.com/docs/guides/auth/auth-smtp) ? [Phone provider setup](https://supabase.com/docs/guides/auth/phone-login) ? [Password and redirect flows](https://supabase.com/docs/guides/auth/passwords)

No push service is configured. The help network uses an authenticated inbox. Precise location access expires with the request. Requesters can revoke it immediately. Set an operational retention policy for expired coordinates before broad use. Render Free sleep and device polling mean the inbox cannot provide guaranteed emergency notification.

The email and recovery redirect must come from the Android Studio app configuration. Allowlist its exact value only after verification and approval while preserving the current Site URL and redirects. Password recovery must consume a recovery session before setting a new password. SMS provider access, push delivery and the real Bibvewadi dataset are separate follow-ups. Empty map cells or `insufficient_data` are valid without qualifying observations.

### Hosted smoke verification

Use an existing non-admin account with no approved responder role for the first command and the allowlisted administrator with no approved responder role for the second. An existing authorized non-admin responder can optionally run the same command with `--collective-read responder`. Only the hidden prompts take account inputs.

```powershell
$BackendOrigin = 'https://rakshachetna-backend.onrender.com'
.\.venv\Scripts\python.exe -m scripts.verify_live_auth --backend-url $BackendOrigin --incident-read --collective-read user
.\.venv\Scripts\python.exe -m scripts.verify_live_auth --backend-url $BackendOrigin --incident-read --collective-read admin
```

The helper reads health, identity, verification, profiles, roles, responder applications, assistance requests and inbox, admin queues, both community map views, and the original incident list, report and heat map. It prints status and match results only. Expect HTTP 200 for authorized reads, HTTP 401 for anonymous protected reads, and HTTP 403 at admin queues for a non-admin or at the inbox for an account without an approved responder role. Test live creation, review and assignment only with separately authorized test writes.

### Phase 1 infrastructure snapshot

Run `python -m scripts.import_osm_infrastructure` locally to refresh the bounded Bibvewadi pilot snapshot under `app/data/`. The importer uses a daily cache and replaces the snapshot only after successful validation. Review coverage, source timestamp, and attribution before including the snapshot in an approved image build. The API does not query Overpass at request time. No database migration is required for these additive fields or the infrastructure endpoint.

The infrastructure layer is ODbL and separate from observation data. Display OpenStreetMap attribution and preserve the license when distributing the snapshot. Pune Police's Bharosa Cell case study lists referrals by police station. Those totals cannot be mapped to street-level incidents. PMC and OpenCity listings need resource-level validation for geography, freshness and reuse rights before import. [OpenStreetMap copyright](https://www.openstreetmap.org/copyright) ? [OpenCity Pune datasets](https://data.opencity.in/dataset/?organization=pune-municipal-corporation) ? [Bharosa Cell case study](https://cprpune.mahapolice.gov.in/wp-content/uploads/2023/05/Bharosa-Cell_-A-Case-Study.pdf)

### Phase 1 report migration and data

Run `python -m scripts.import_osm_infrastructure --osm-map` for the bounded OSM map API fallback when Overpass fails. The checked-in snapshot is an ODbL extract. Keep its source and attribution and retain the same pilot coverage in Android. A fresh snapshot within the cache window is reused.

Phase 1 reporting adds `0004_community_reports`. After separate live approval, verify the recovery point and that `alembic current` reports `0003_community_workflows`. Use the dedicated migrator, the verified TLS settings, and the same private dotenv invocation documented for 0003. Replace its upgrade command with `alembic upgrade 0004_community_reports`, then rerun `alembic current` and `alembic check`. With Auto-Deploy off, manually deploy the reviewed backend commit only after the checks pass. Verify health and authenticated GET access to reports, the map, area risk, and infrastructure. The downgrade discards report category, description, and incident deduplication information. Obtain separate approval before any live downgrade.

After deploying Phase 1, run these commands from a private terminal using existing accounts without approved responder roles. The helper reads reports, the map, area risk, infrastructure, and existing workflows. It checks the new area-risk fields and snapshot attribution. It makes no application writes.

```powershell
$BackendOrigin = 'https://rakshachetna-backend.onrender.com'
.\.venv\Scripts\python.exe -m scripts.verify_live_auth --backend-url $BackendOrigin --incident-read --collective-read user --phase1-read
.\.venv\Scripts\python.exe -m scripts.verify_live_auth --backend-url $BackendOrigin --incident-read --collective-read admin --phase1-read
```

### Firebase assistance push rollout

Review a fresh recovery point and obtain explicit live approval. In PowerShell at the repository root, run with the current dedicated migrator and trusted CA.

```powershell
$python = '.\.venv\Scripts\python.exe'
$migrationFile = Join-Path $env:LOCALAPPDATA 'RakshaChetna/backend-connections/migration.env'
& $python -m dotenv -f $migrationFile run -- $python -m alembic current
# Proceed only after approval and confirmation of 0004_community_reports.
& $python -m dotenv -f $migrationFile run -- $python -m alembic upgrade 0005_assistance_push
if ($LASTEXITCODE) { throw 'Upgrade failed' }
& $python -m dotenv -f $migrationFile run -- $python -m alembic current
if ($LASTEXITCODE) { throw 'Revision verification failed' }
& $python -m dotenv -f $migrationFile run -- $python -m alembic check
if ($LASTEXITCODE) { throw 'Schema drift check failed' }
```

Confirm 0005_assistance_push and no schema drift before manually deploying the reviewed backend commit. In the existing Render service Environment page, set FIREBASE_SERVICE_ACCOUNT_JSON to the full contents of the private Firebase Admin service-account file for the Android Firebase project. Enter it directly in Render. Keep the file and its contents out of Git, logs, chat and client builds. The project must have the FCM API enabled and the account must be authorized to send messages. Leave the variable unset for inbox-only operation. No other new settings are required.

The outbox is transactional. The worker claims and rechecks current eligibility and expiry, attempts each installation at most three times, and retires expired 24-hour bindings. Provider timeouts can be ambiguous, so Android verifies the active binding UUID and deduplicates by request UUID. Render Free sleep pauses dispatch. Push is best effort and the inbox remains available. A live downgrade drops push bindings and delivery history and requires separate approval.

After deployment, verify health and existing authenticated reads. Use authorized test accounts and a physical Android device for permission, token refresh, account change, sign-out, delivery, tap navigation and inbox deduplication acceptance. Keep test messages generic and verify that provider acceptance alone is not reported as device delivery.
