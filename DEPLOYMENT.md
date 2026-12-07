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

Keep `RAKSHA_DATABASE_URL`, `DATABASE_URL`, and `RAKSHA_MIGRATION_DATABASE_URL` out of the web service. The verified ES256 path does not require a publishable key. Keep one worker for the bounded per-process limiter. Use the host's HTTPS URL in release builds and treat server cold-start failures as retryable queue delays.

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
