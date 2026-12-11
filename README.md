# RakshaChetna Backend

RakshaChetna's FastAPI service exposes liveness, database readiness, verified identity, and owner-scoped incident APIs. It records device-reported incidents, SOS events, evidence metadata, and alert intent. Supabase is the initial provider for PostgreSQL and Auth. Liveness and isolated tests run without external credentials.

## Setup on Windows

From the repository root on the `backend` branch, use Python 3.14.6:

```powershell
python --version
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements-dev.txt
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

Use `requirements.txt` for runtime-only installs. `requirements-dev.txt` layers the development tools on the runtime lock. Both files pin the dependency set resolved on CPython 3.14 on Windows. Recheck the locks on your target platform before deployment. The local environment file is optional.

## Supabase session pooler

1. Copy the **Session pooler** URL from the Supabase Connect panel into the ignored `.env` as `RAKSHA_DATABASE_URL`. A standard `postgresql://` URL selects Psycopg 3 automatically.
2. Download the root certificate from **Database Settings → SSL Configuration**. Save it under the ignored `.certs/` directory and set `RAKSHA_DATABASE_SSL_ROOT_CERT=.certs/prod-ca-2021.crt`. [Supabase certificate setup](https://supabase.com/docs/guides/database/psql)
3. Start Uvicorn locally and check `/api/v1/health` and `/api/v1/health/db`. The engine enforces `sslmode=verify-full`, including hostname verification. Readiness runs `SELECT 1` in a read-only transaction and returns a generic HTTP 503 on a connection or certificate failure.

Use the administrative connection for authorized local inspection only. Application queries use the dedicated runtime login. Treat the existing Supabase API roles and Android grants as part of the current client contract.

## HTTP endpoints

| Path | Expected response |
| --- | --- |
| `GET /api/v1/health` | HTTP 200 with `{"status":"ok"}`. |
| `GET /api/v1/health/db` | HTTP 200 with `{"status":"ok"}` when a configured PostgreSQL connection responds to `SELECT 1`. HTTP 503 with `{"status":"unavailable"}` when unconfigured or unavailable. |
| `GET /api/v1/auth/me` | HTTP 200 with the verified `user_id` UUID. HTTP 401 for missing or rejected credentials and HTTP 503 if Auth is unavailable. |
| `GET /docs`, `GET /redoc`, `GET /openapi.json` | FastAPI's interactive documentation and OpenAPI specification. The documentation HTML uses externally hosted UI assets. |
| `GET /` | Existing compatibility message. |

## Environment variables

| Variable | Default | Purpose |
| --- | --- | --- |
| `RAKSHA_ENVIRONMENT` | `local` | Environment label. Values are `local`, `test`, `staging`, and `production`. |
| `RAKSHA_LOG_LEVEL` | `INFO` | Application logger threshold. Values are `DEBUG`, `INFO`, `WARNING`, `ERROR`, and `CRITICAL`. Uvicorn controls its own logging. |
| `RAKSHA_DATABASE_URL` | Empty | Legacy local database-readiness probe only. `DATABASE_URL` is also accepted. Use this administrative inspection path in the local environment only. |
| `RAKSHA_RUNTIME_DATABASE_URL` | Empty | FastAPI's dedicated `raksha_runtime` login. Required for database readiness in staging and production. |
| `RAKSHA_MIGRATION_DATABASE_URL` | Empty | Alembic's dedicated `raksha_migrator` login. Supply it only to the migration process. |
| `RAKSHA_DATABASE_SSL_ROOT_CERT` | Empty | Path to the trusted PostgreSQL CA file. When unset, libpq uses its configured CA source. Certificate and hostname verification are always required. |
| `RAKSHA_SUPABASE_URL` | Empty | Supabase project HTTPS origin. |
| `RAKSHA_JWT_ISSUER` | Empty | Exact expected issuer, typically the project origin plus `/auth/v1`. |
| `RAKSHA_JWT_AUDIENCE` | Empty | Expected access-token audience, typically `authenticated`. |
| `RAKSHA_SUPABASE_PUBLISHABLE_KEY` | Empty | Optional `sb_publishable_` key to enable server-side verification of legacy HS256 tokens. |
| `RAKSHA_CORS_ORIGINS` | `[]` | JSON array of explicit browser origins, such as `["http://localhost:3000"]`. |

Keep real values in your environment or an ignored `.env`. Use placeholder values in examples and keep credentials, tokens, connection URLs, and sensitive incident details out of logs. Invalid typed configuration fails fast. For local liveness and isolated tests leave the database URL empty.

## Architecture and database ownership

- `app/main.py` wires together the application and owns the engine lifecycle. Opening the app does not open a database connection.
- `app/core/` holds typed settings. `app/api/v1/` holds the versioned routes. `app/api/dependencies.py` exposes verified identity through `CurrentUser`. The provider interface lives in `app/services/auth.py`.
- `app/database.py` holds SQLAlchemy engine and session factory helpers. Future writes should use `session_factory.begin()` so the transaction commits on success and rolls back and closes on failure.
- `app/models/`, `app/schemas/`, and `app/services/` hold ORM metadata, API contracts, and service logic. Add repositories when there are queries to share.
- `migrations/` manages only `raksha_backend`. Its initial revision records an empty baseline in `raksha_backend.alembic_version`. The provisioning administrator creates the roles and schema separately.

## Phase 8.5.2 verification

The Windows environment connected to PostgreSQL 17.12 through the session pooler with certificate and hostname verification. Both FastAPI health routes returned HTTP 200. The catalog audit confirmed a read-only transaction and examined metadata without querying application records.

The existing Android data model uses `public.profiles`, `public.safety_preferences`, and `public.trusted_contacts`. They have authenticated owner-scoped RLS, an update timestamp trigger on each table, and UUID foreign keys to `auth.users`. An Auth trigger calls `raksha_private.provision_account`. No incident table or Alembic version table appeared in the inspected catalog. The connected administrator owns these tables and bypasses RLS. Broad default grants on new `public` objects are another reason to keep future backend objects in a dedicated schema with explicitly reviewed ACLs.

The client-to-pooler connection was verified. PostgreSQL reported `pg_stat_ssl.ssl = false` for the pooler-to-database leg of the audited session. Review SSL enforcement separately before deployment because changing it can interrupt connections. [Supabase pooler TLS behavior](https://supabase.com/kb/troubleshooting/pg_stat_ssl-shows-ssl-false-when-connecting-via-the-connection-pooler-59edc3)

Keep `public`, `auth`, and `raksha_private` outside Alembic ownership for the first rollout. In staging, constrain autogenerate to the new backend schema and keep its version table there. Verify the existing Android account provisioning and owner-scoped CRUD flows before any approved rollout. No roles, schema objects, policies, grants, Auth settings, or Alembic state were changed in Phase 8.5.2.

## Phase 8.5.3 Auth verification

The authorized live test returned HTTP 200 for Supabase sign-in and `/api/v1/auth/me`. The issued token used ES256 and the returned UUID matched. Both health endpoints returned 200. Missing and invalid credentials returned 401. The original failure was a trailing slash in the configured issuer. The local setting was corrected to match the issuer advertised by Supabase discovery exactly. The smoke script also passes the prompted publishable key to the legacy verifier in memory.

The project's public JWKS returned HTTP 200 with one ES256 key. FastAPI verifies ES256 and RS256 tokens locally using signing keys cached for up to five minutes. An unknown key ID can trigger refresh, throttled to one attempt every five seconds. Expired cached keys require refresh. Supabase or its CDN may also cache JWKS. Legacy HS256 verification is opt-in and calls the project's HTTPS `/auth/v1/user` endpoint with a publishable key, then checks the verified token claims against the returned user ID. Anonymous and service-role credentials are rejected. [Supabase JWT signing keys](https://supabase.com/docs/guides/auth/signing-keys)

### Authorized live smoke test

Run `python -m scripts.verify_live_auth` from the repository root with the project virtual environment active. The script prompts privately for an existing test account and a publishable key if needed. Use `--existing-token` to supply an access token and expected UUID at the hidden prompts instead. An interactively supplied publishable key applies only to that run. A separate running backend needs its own environment configuration for legacy HS256.

Set `RAKSHA_JWT_ISSUER` to the exact issuer advertised by Supabase discovery. For this project the issuer ends in `/auth/v1` without a trailing slash. The script displays an allowlisted algorithm from the presented JWT header, confirms it only after successful verification, and reports the UUID comparison as a boolean. Local debug diagnostics report reason codes such as `issuer_mismatch`, `audience_mismatch`, `unknown_signing_key`, `signature_invalid`, and `legacy_publishable_key_missing`. HTTP clients still receive generic errors.

1. Use an existing authorized test account and a normal Supabase sign-in flow. Use its short-lived user access token. Keep the token in memory using a private credential prompt or a local test client with request logging disabled.
2. Start FastAPI on loopback. Request `GET /api/v1/auth/me` without a header and confirm HTTP 401. Repeat with the access token in the `Authorization: Bearer` header. Confirm HTTP 200 and compare the returned UUID locally with the test account ID.
3. Repeat with the expired token and confirm HTTP 401. Record only statuses and whether the UUID matched. Clear the token from the client. Avoid putting tokens in shell commands, history, URLs, files, or shared screenshots.

## Phase 8.5.4 database roles and migration scope

- `raksha_migrator` owns the dedicated schema and runs Alembic. Alembic checks the effective login and schema ownership, scopes reflection to that schema, and rejects ORM metadata outside it. The baseline adds only the version marker. Downgrade removes the marker and keeps the version table, schema, and roles. Review the SQL of every future revision because autogenerate filters do not sandbox handwritten migration operations.
- `raksha_runtime` has database CONNECT and backend schema USAGE. On each pooled checkout FastAPI clears temporary objects, resets the search path to `pg_catalog, pg_temp`, and checks the effective login, ownership, memberships, role flags, persistent schema creation privileges, and effective access to existing Android/Auth objects. Use explicit `raksha_backend` qualification for backend tables and routines and `pg_catalog` for PostgreSQL catalog SQL. ORM metadata uses `raksha_backend` by default. Never resolve a backend relation through the session search path.
- Existing database-wide PUBLIC privileges remain in place. Inherited TEMP allows temporary tables during a checkout. The checkout cleanup removes pooled temporary shadow objects before reuse. Built-in large-object functions such as `lo_create` can also remain executable through PUBLIC. A caller with direct runtime SQL access could create persistent large objects and consume storage, even without schema or table creation privileges. The backend does not use these functions. Parameterize application SQL, keep the runtime login private, and investigate unexpected ownership or storage growth. The ownership guard can reject a later checkout if the runtime role acquires object ownership. This policy enforces permanent schema and table isolation while retaining explicitly accepted managed PostgreSQL capabilities. Both connection paths require certificate and hostname verification. The legacy local URL is limited to the read-only health probe.
- Future incident operations must derive the owner from `CurrentUser.user_id`. Bind that UUID in every read, update, and delete predicate and assign it server-side at insert. Direct PostgreSQL connections do not inherit the caller's Supabase JWT context. For RLS defense in depth, set a transaction-local backend user ID after verifying the token, deny access when the value is absent, and check ownership with both `USING` and `WITH CHECK`. Use parameterized queries and test owner isolation and connection-pool reuse. A custom PostgreSQL setting is application-supplied context and relies on the trusted backend setting it correctly.

### Provisioning plan for the existing Supabase project

Use the existing project and the completed disposable PostgreSQL 17.12 rehearsal. **Obtain explicit approval for the reviewed live write batch before running provisioning, password changes, upgrades, downgrades, or cleanup.** The optional staging helper remains isolated from the existing project. Use the commands below for the existing project.

1. **Establish recovery.** In Database > Backups, verify an available recovery point and record its timestamp and recovery scope. If managed backups are unavailable, create an authorized logical backup in an access-controlled directory outside the repository. Include required application and Auth data, verify the backup contents and checksum privately, and review recovery limits for managed schemas, roles, Auth settings, and Storage. The default Supabase CLI dump excludes managed schemas and is not a complete Auth backup. A schema-only snapshot is a comparison artifact. Stop if you cannot establish adequate recovery. [Supabase backup scope](https://supabase.com/docs/guides/platform/backups)
2. **Capture a before-state.** Confirm the exact project in the dashboard and copy the Session pooler hostname and project reference. Use the project CA and `verify-full`. Run the read-only catalog preflight below immediately before any approved writes. Expect the intended administrator, read-only mode, and no collisions. Capture metadata for Android-facing tables, RLS, Auth provisioning triggers, schema owners, and ACLs for a post-change comparison. Confirm `raksha_backend` is outside the Data API exposed schema list. Record a baseline health and existing test-account sign-in/read result. Leave Auth, TLS enforcement, pooler settings, and database-wide PUBLIC grants untouched.
3. **Review the exact SQL.** Read `db/provision_backend.sql`, `db/verify_backend.sql`, and `db/rollback_backend_baseline.sql`. Provisioning is a bounded transaction. It creates two roles and one schema, temporarily grants the provisioner SET ROLE access to create the schema, and grants runtime schema USAGE. It uses existing database CONNECT through PUBLIC and does not edit any PUBLIC ACL or existing default privileges. New routines can inherit standard PostgreSQL EXECUTE defaults, so keep backend schema USAGE restricted and review every future routine grant. The offline Alembic plan should create only `raksha_backend.alembic_version` and insert `0001_backend_baseline`.
4. **Apply the approved provisioning batch.** Use a private PowerShell terminal. Execute the provisioning script, set distinct passwords with psql?s hidden prompts, then run the verification SQL. Stop if either unexpected runtime access result set returns rows, or if ownership, membership, or grants differ from the plan.
5. **Validate both hosted logins before cutting over.** Use `raksha_migrator.<project-ref>` and `raksha_runtime.<project-ref>` for the shared session pooler. Verify the effective SQL identities and TLS connectivity. Provide `RAKSHA_MIGRATION_DATABASE_URL` only to the Alembic process, using an interactive secret input or secret store. Provide `RAKSHA_RUNTIME_DATABASE_URL` only to FastAPI. Run the approved migration, verify the revision and drift, then check both health endpoints and denied runtime access. Compare the existing Auth and Android-facing metadata and repeat the existing test-account smoke checks. Keep current Android clients on their current connection path throughout. [Supabase custom pooler users](https://supabase.com/kb/troubleshooting/tenant-or-user-not-found)
6. **Roll back narrowly if needed.** Stop use of the new credentials. For an approved rollback after a successful upgrade, run `python -m alembic downgrade base` with the migration login. For approved full removal, run the rollback SQL as the provisioner. It checks that the version table is empty, uses restrictive drops, and aborts the transaction on unexpected dependencies. Leave the shared database untouched if cleanup fails and inspect the dependencies. A project-wide restore is an incident recovery decision because it may rewind unrelated Android or Auth activity.

#### Windows terminal commands

Set the following parameters using the **existing project** values locally. The password is prompted by psql. The CA path below uses the configured Supabase CA file. Use a new private terminal for this sequence.

```powershell
$RakshaHost = Read-Host 'Existing project Session pooler hostname'
$RakshaRef = Read-Host 'Existing project reference'
$RakshaCa = (Resolve-Path '.certs/prod-ca-2021.crt').Path
$RakshaPsql = "host=$RakshaHost port=5432 dbname=postgres user=postgres.$RakshaRef sslmode=verify-full sslrootcert=/raksha-ca.crt gssencmode=disable connect_timeout=8"
function Invoke-RakshaPsql {
    docker run --rm -it --mount "type=bind,source=$((Resolve-Path db).Path),target=/sql,readonly" --mount "type=bind,source=$RakshaCa,target=/raksha-ca.crt,readonly" postgres:17-alpine psql -X -W -v ON_ERROR_STOP=1 -d $RakshaPsql @args
}
Invoke-RakshaPsql -f /sql/staging_preflight.sql
```

Provisioning and cleanup below require explicit approval. Use the rollback command only after the approved downgrade and dependency review.

```powershell
Invoke-RakshaPsql -f /sql/provision_backend.sql
Invoke-RakshaPsql -c '\password raksha_migrator' -c '\password raksha_runtime'
Invoke-RakshaPsql -f /sql/verify_backend.sql
# Approved full removal only
Invoke-RakshaPsql -f /sql/rollback_backend_baseline.sql
```

Use the dedicated migration login through `RAKSHA_MIGRATION_DATABASE_URL`. Review the offline plan first. Run upgrade and downgrade only in their respective approved batches.

```powershell
python -m alembic upgrade head --sql
python -m alembic upgrade head
python -m alembic current
python -m alembic check
# Approved rollback only
python -m alembic downgrade base
```

#### Hosted compatibility risks

The pre-approval recheck validated all four backup-manifest entries and decoded the full archive. All 11 catalog sections matched the saved before-state, and both health endpoints returned HTTP 200. The fresh authorized account check returned HTTP 200 for sign-in and verified identity, with ES256 and a matching UUID. The authorized Android read checks passed. The approved provisioning transaction committed. Strong distinct role passwords were generated locally. Both hosted role logins passed and revision 0001_backend_baseline was applied. The runtime cannot access the migration version table.

The dedicated credentials are stored separately in restricted files outside the repo and OneDrive at `%LOCALAPPDATA%/RakshaChetna/backend-connections/runtime.env` and `migration.env`. The original local .env remains in place. Pass only the runtime file to FastAPI. Supply the migration file only to a migration subprocess.

## Incidents, Android integration, and deployment

Incident API contracts, owner isolation, pagination, retry behavior, and physical-phone steps are in [ANDROID_INTEGRATION.md](ANDROID_INTEGRATION.md). Use OpenAPI for schema generation. Send only device-reported summaries and optional consented location. SOS alert records report `not_sent` because no delivery provider is connected. The heat map shows only the signed-in user's coarse, thresholded high/critical incident counts. The backend does not infer public risk or process evidence files.

Revision `0002_incident_storage` is the incident schema migration. It creates only three backend tables with owner RLS and grants restricted runtime access. Local PostgreSQL upgrade, downgrade, re-upgrade, and drift checks passed. The separately approved `0002_incident_storage` revision is applied to the existing project. Both hosted roles passed verification. Live Alembic reported no drift, runtime reads were verified, and protected relation metadata and database/schema ACLs matched the before-state.

```powershell
$runtimeFile = Join-Path $env:LOCALAPPDATA 'RakshaChetna/backend-connections/runtime.env'
$migrationFile = Join-Path $env:LOCALAPPDATA 'RakshaChetna/backend-connections/migration.env'
.\.venv\Scripts\python.exe -m uvicorn app.main:app --env-file $runtimeFile --host 127.0.0.1 --port 8000 --no-access-log
# Separate migration terminal. These two commands are read-only or offline.
.\.venv\Scripts\python.exe -m dotenv -f $migrationFile run -- .\.venv\Scripts\python.exe -m alembic current
.\.venv\Scripts\python.exe -m dotenv -f $migrationFile run -- .\.venv\Scripts\python.exe -m alembic upgrade 0001_backend_baseline:0002_incident_storage --sql
```

For deployment use [DEPLOYMENT.md](DEPLOYMENT.md). The Docker build contains only the application and runtime dependencies. No hosting account or deployment has been created. The pooler-to-database connection previously reported no TLS. Review the upstream leg separately before any use beyond the academic prototype.

The Render handoff in the deployment guide includes the exact dashboard settings and public HTTPS smoke commands. Production startup accepts only the restricted runtime connection and requires the CA and JWT settings.

## Validation

```powershell
.\.venv\Scripts\python.exe -m pip check
.\.venv\Scripts\python.exe -m ruff check .
.\.venv\Scripts\python.exe -m ruff format --check .
.\.venv\Scripts\python.exe -m pytest -q
.\.venv\Scripts\python.exe -m alembic heads
```

The automated suite uses in-process HTTP requests, mocked authentication and database probes, and disposable PostgreSQL for incident persistence and permissions. For the PostgreSQL tests supply TEST_RAKSHA_PG_RUNTIME_URL for the loopback-only raksha_test database and TEST_RAKSHA_PG_CA for its trusted certificate. Provision the disposable roles and migrate to head before running the suite. See [the development checklist](DEVELOPMENT_CHECKLIST.md) for follow-up integration work.

## On-device safety boundary

Android owns sensor processing, AI inference, speech recognition, multimodal risk fusion, and local emergency behavior. These must work with network access disabled. Future backend work may support incident synchronization, network-delivered alerts, evidence management, and geographical risk heat maps. Any incident sync should queue locally and resume when connectivity and authentication return.

## Collective backend development

The development branch adds authenticated profile extensions, Supabase-authoritative verification status, multiple administrator-approved responder roles, a locality-matched assistance inbox, moderated community reports and a separate coarse observed-risk map. Evidence sync also accepts optional recording origin, duration and activation reason while preserving legacy request hashes. The existing trusted-contact flow and private incident map remain in place. [Android API contracts](ANDROID_INTEGRATION.md)

The pilot map uses a configurable Bibvewadi grid. The official NCRB Crime in India methodology describes reporting and validation across police stations and districts. That publication does not establish a licensed, neighbourhood-level geocoded incident feed for Bibvewadi. No public records were imported. The map returns insufficient data until enough eligible moderated observations exist. Basemap geometry, news and geographic context do not count as incident evidence. [NCRB methodology](https://www.ncrb.mha.gov.in/uploads/files/7CIIMethodology2024.pdf)

Revision `0003_community_workflows` is prepared for approved deployment. Profile verification needs the project's publishable key on the backend. Auth delivery configuration, admin account selection, hosted migration approval, and Android integration remain separate rollout actions. Assistance uses an authenticated inbox. See the deployment guide for rollout, provider requirements, and limitations. [Deployment guide](DEPLOYMENT.md)

### Community map layers

The Phase 1 API adds coarse cell geometry, privacy-safe threshold status, and explanations. Keep its experimental reported-risk layer separate from the OSM infrastructure snapshot. See the [Android contract](ANDROID_INTEGRATION.md) and [snapshot refresh instructions](DEPLOYMENT.md).
