# Phase 8.5 development checklist

## 8.5.1 FastAPI backend foundation

- [x] Verify the backend branch and baseline working tree.
- [x] Create and populate the local Python 3.14.6 virtual environment.
- [x] Pin runtime and development dependencies in UTF-8 requirements files.
- [x] Add typed settings and a placeholder-only environment template.
- [x] Add versioned liveness and database readiness routes.
- [x] Prepare PostgreSQL engine lifecycle, transaction handling, and an empty Alembic scaffold.
- [x] Remove the legacy incident, risk, and sensor routes from the active API.
- [x] Add isolated tests and verify local startup, health responses, and OpenAPI.
- [x] Document setup, security expectations, and the on-device boundary.

## 8.5.2 Supabase connectivity and read-only inspection

- [x] Verify the backend branch and confirm `.env` is ignored and untracked.
- [x] Verify session-pooler connectivity with the Supabase CA and hostname checking.
- [x] Verify HTTP 200 for liveness and PostgreSQL readiness under local Uvicorn.
- [x] Inventory the application tables, columns, constraints, indexes, grants, RLS, and Auth trigger dependencies in read-only catalog transactions.
- [x] Identify broad current database privileges and risks from inherited default grants.
- [x] Run Pytest, Ruff lint and format checks, and pip dependency checks.
- [x] Document secure setup and migration ownership. No business records were queried and no database changes were made.

## 8.5.3 Supabase Auth and authorization foundation

- [x] Inspect the public JWKS and confirm an ES256 verification key is published.
- [x] Add provider-independent identity, JWKS and legacy verification, and the protected identity endpoint.
- [x] Test credential rejection, key rotation, provider outages, and protected access without live accounts.
- [x] Document Auth settings and the authorized live smoke test.
- [x] Reverify both health endpoints (HTTP 200) and missing and invalid credentials (HTTP 401) using the local application with the configured Supabase database.
- [x] Investigate live sign-in HTTP 200 followed by identity HTTP 401. Supabase discovery confirmed the configured issuer had an extra trailing slash. Correct the local issuer, forward the prompted publishable key to the legacy verifier, and cover both paths with regression tests.
- [x] Close Phase 8.5.3. The authorized live run returned HTTP 200 for Supabase sign-in, verified identity, liveness, and database readiness. The access token used ES256 and the UUID matched. Missing and invalid credentials returned HTTP 401. The actual failure was the extra trailing slash in the local issuer, corrected to match discovery exactly.

## 8.5.4 Restricted database roles and Alembic foundation

- [x] Prepare isolated migration and runtime roles, a dedicated backend schema, and reviewable provisioning SQL.
- [x] Separate connection settings and preserve certificate and hostname verification.
- [x] Scope Alembic to the backend schema and add a versioned baseline.
- [x] Verify provisioning, restricted runtime TLS readiness, denied access, migration isolation, upgrade, downgrade, and re-upgrade on disposable PostgreSQL 17.12.
- [x] Specify verified-subject ownership enforcement for future incident operations.
- [x] Audit live Supabase PostgreSQL 17.12 over the certificate-verified session pooler in a read-only transaction. No collision for `raksha_runtime`, `raksha_migrator`, `raksha_backend`, or an existing Alembic version table.
- [x] Confirm `PUBLIC` has database CONNECT and TEMP and schema USAGE on `public` without schema CREATE. `PUBLIC` also has EXECUTE on built-in large-object creation functions. Documented the residual persistent large-object and storage risks.
- [x] Confirm existing Android table RLS and the Auth provisioning trigger are present. PostgREST DDL watchers are enabled, and the automatic RLS trigger is scoped to `public`. Check the effective exposed schemas in the dashboard and observe DDL-trigger effects during an approved hosted change.
- [ ] Rehearse provisioning and reversal as the hosted non-superuser administrator, including temporary SET ROLE, residual creator ADMIN grants, custom-role session pooler logins, and Alembic rollback.
- [x] Retain the existing Supabase project and its PUBLIC grants. Accept inherited TEMP, reset the search path and discard temporary objects at checkout, and check persistent privileges and isolation on each checkout.
- [x] Verify the revised policy against disposable PostgreSQL 17.12 retaining PUBLIC TEMP and large-object EXECUTE. Confirm TLS readiness, temp-shadow cleanup, persistent DDL and protected-table denials, privilege drift detection, and the isolated Alembic baseline.
- [x] Select the existing Supabase project for the hosted rollout. Use the completed disposable PostgreSQL rehearsal as the preliminary migration test.
- [x] Recheck the hosted catalog read-only over verified TLS. Proposed role/schema names remain available and no Alembic version table exists.
- [x] Review provisioning SQL and offline baseline. Remove PUBLIC ACL changes from the provisioning batch and prepare a restrictive baseline rollback script.
- [x] Create a full database logical archive and a separate Android/Auth schema snapshot with Docker PostgreSQL 17.12 over the verified session pooler. Keep them and their manifests outside the workspace and OneDrive under restricted Windows ACLs. Ignore backup locations and archives in Git.
- [x] Decode the entire archive, verify SHA-256 hashes and archive coverage, and restore the Auth and Android application schemas with their data into a network-isolated, disposable PostgreSQL container. Verify the eight Android RLS policies, Auth provisioning trigger, table and column grants, and RLS flags. Remove the disposable container after verification.
- [x] Capture the read-only hosted schema, grant, RLS, trigger, role, and extension metadata. Verify both health endpoints return HTTP 200 and missing or invalid credentials return HTTP 401. Confirm role and schema names remain available and the version table is absent.
- [x] Reconfirm all four backup hashes and sizes, decode the full archive again, and compare all 11 catalog sections to the backed-up metadata. Recheck health (HTTP 200), rejected credentials (HTTP 401), and the exact offline baseline SQL.
- [ ] Confirm dashboard recovery availability if using managed backups. The local archive covers database contents, and the restore rehearsal covers the Android and Auth schemas. Full hosted recovery, including Vault dependencies, managed service configuration, Storage files, and dashboard Auth settings, remains unverified.
- [x] Record the fresh authorized Auth smoke check. Supabase sign-in and the verified identity endpoint returned HTTP 200, with ES256 and matching UUID.
- [x] Confirm the existing Android account can read Profile, Trusted Contacts, and Safety Preferences before starting the live write batch.
- [x] Apply the approved provisioning transaction and verify the new schema owner, role flags, and basic privileges read-only. The runtime role has schema USAGE only and the migrator owns the backend schema.
- [x] Generate distinct role credentials in memory, store them in separate restricted local files, and verify both hosted logins over certificate-verified TLS.
- [x] Receive conditional approval for the reviewed Phase 8.5.4 batch. Recheck SQL and migration file hashes, backup manifest, and read-only live preflight. Hold all writes until the authenticated identity and Android reads pass.
- [x] Apply the approved 0001 baseline with the hosted migration role. Verify restricted runtime readiness, migration-table isolation, existing Android RLS and the Auth provisioning trigger.
- [ ] Confirm post-baseline Android device sign-in and existing Profile, Trusted Contacts, and Safety Preferences reads.

## 8.5.5 Incident and SOS APIs

- [x] Implement authenticated incident lifecycle, durable-ID synchronization, SOS event and alert intent recording, evidence metadata, reports, and private aggregated heat maps.
- [x] Verify RLS and explicit ownership, concurrency, rollback-safe writes, database constraints, input validation, pagination and rate limiting on disposable PostgreSQL.
- [x] Rehearse revision 0002 upgrade, downgrade, re-upgrade and Alembic drift check locally.
- [x] Apply only the separately approved 0002 revision to the existing hosted project. Verify Alembic has no drift, RLS is enabled, guarded runtime reads succeed, and protected relation metadata and database/schema ACLs match the before-state.
- [x] User confirmed authenticated incident history, report, and heat-map reads returned HTTP 200 on the hosted backend.

## 8.5.6 Android integration

- [x] Document API contracts, secure local connectivity, retry behavior, and the offline device boundary.
- [x] User confirmed all 13 Android physical-device acceptance tests passed, including offline SOS synchronization without duplicates, evidence metadata attachment, and account isolation.

## 8.5.7 Deployment preparation

- [x] Build and smoke-test the non-root Docker image with TLS-verified disposable PostgreSQL. Document the Render Free academic deployment option and restricted credentials.
- [x] Build the production image and verify both health routes and missing-auth denials against the existing Supabase runtime login. Prepare the Render Dashboard handoff and HTTPS smoke helper.
- [x] Deploy the backend to Render Free at `https://rakshachetna-backend.onrender.com`.
- [x] Recheck database readiness after the project owner corrected `RAKSHA_RUNTIME_DATABASE_URL` and redeployed. Both public health endpoints return HTTP 200.
- [x] Verify the hosted identity, incident history, report, and heat-map endpoints return HTTP 401 without credentials. Verify the identity endpoint rejects an invalid bearer token.
- [x] User confirmed Supabase sign-in succeeded, the access token was verified with ES256, the hosted identity endpoint returned HTTP 200, and the authenticated user UUID matched. Hosted incident history, report, and heat-map reads also returned HTTP 200.
- [x] Record the Android API base and Render Free cold-start and filesystem limitations.

## Stable development checkpoint

- [x] Recheck both deployed HTTPS health endpoints after the runtime URL correction. Both returned HTTP 200 with `{"status":"ok"}`.
- [x] Recheck hosted anonymous denial for identity, incident history, report, and heat map. Each returned HTTP 401. The identity endpoint also denied an invalid bearer token.
- [x] Record the Android integration handoff at `https://rakshachetna-backend.onrender.com/api/v1` and the user-confirmed device acceptance results.
- [x] Verify private environment files, certificates, and database backups are outside Git's visible file set. Check visible files for known local credential values and common secret formats.
- [x] Record the previously verified hosted authenticated reads and Android physical-device acceptance as user-confirmed results.

This is a development checkpoint. Release approval and the remaining open checks are separate.

## Follow-up

### Collective backend development checkpoint

- [x] Implement owner-only profiles with optional legacy-name and SOS-preference initialization, plus Supabase-authoritative verification reads.
- [x] Add multiple approved responder roles, private admin bootstrap configuration, self-review protection, suspension and audit records.
- [x] Implement locality matching, idempotent assistance creation, concurrent acknowledgement, cancellation, expiration and consent-gated assigned location. Notification delivery remains inbox-only.
- [x] Add moderated contributions, public-source provenance and a separate thresholded community map. Import no unverified datasets.
- [x] Extend evidence metadata while preserving legacy replay hashes. Keep recordings local.
- [x] Rehearse additive revision 0003, downgrade and re-upgrade on disposable PostgreSQL. Verify migration drift, RLS and workflow behavior with the restricted role.
- [x] Final local verification passed with 59 tests and zero skips on disposable PostgreSQL. Ruff lint and format, dependency checks, Docker build and image OpenAPI smoke, and Git diff checks passed. One existing Starlette TestClient deprecation warning remains.
- [x] On 2026-12-11, confirmed the existing hosted project is on `0002_incident_storage` in a read-only transaction. Confirmed new tables and evidence columns are absent, and verified the hosted runtime TLS connection and privilege guard.
- [x] Generated and reviewed the offline 0002-to-0003 SQL. It adds seven tables, 17 RLS policies, and three nullable evidence fields without rewriting existing records. New grants target the runtime role and new objects.
- [x] Prepared the ordered rollout, manual Git commands, Render settings, admin bootstrap, read-only hosted smoke commands, and Android contracts.
- [ ] Obtain explicit approval, then apply revision 0003 with the hosted migration role and redeploy.
- [ ] Configure the backend publishable key and trusted administrator UUIDs in Render, then run hosted read-only user and admin smoke checks.
- [ ] Verify real email confirmation and recovery, and phone OTP when an approved SMS provider is available. Push delivery and a verified Bibvewadi dataset remain separate follow-ups.
- [ ] Integrate the new Android screens and test hosted workflows on-device. Configure push delivery and an expired-location retention policy before relying on the inbox beyond the prototype.

### Existing infrastructure follow-up

- [ ] Review the pooler-to-database TLS setting and coordinate any SSL-enforcement change separately.
- [ ] Review and rehearse the application-owned migration baseline before any upgrade or stamp.

### Phase 1 community map

- [x] Add GeoJSON cell geometry, a privacy-safe publication band, explanations, and an Android contextual-only indicator.
- [x] Add an independent OSM infrastructure snapshot importer and read-only layer.
- [ ] Verify genuine observation sources suitable for street-level scoring.
- [ ] Verify finer-grid privacy and threshold behavior before changing production cell resolution.
- [x] Provide a standalone synthetic UI fixture with no database, API, or production scoring path.

- [x] Retrieve and validate an attributed Bibvewadi OSM infrastructure snapshot using small map API tiles after the Overpass fallback failed.
- [x] Add report category, optional private description, and explicit incident-ownership and consent checks with duplicate protection.
- [ ] Review recovery point and obtain explicit approval before applying revision 0004 and deploying this checkpoint.
- [x] Rehearse 0003 to 0004, downgrade, re-upgrade, and schema drift on disposable PostgreSQL 17 with verified TLS. All 63 tests passed, including the database-backed suite.
- [x] Reconfirm hosted 0003, report runtime grants and RLS, and absence of 0004 column and index collisions. Verify a fresh private recovery archive by offline decode, coverage inspection and three manifest hashes. Review the offline migration SQL.

### Firebase assistance push

- [x] Add Supabase-authenticated installation registration and invalidation, a transactional PostgreSQL outbox, privacy-safe FCM dispatch, and provider-acceptance status.
- [x] Rehearse 0005 upgrade, downgrade, re-upgrade and schema drift on isolated PostgreSQL 17 with verified TLS. All 66 tests passed, including the database-backed registration and delivery-state checks.
- [ ] Obtain live migration approval, configure the private Render Firebase credential, and verify end-to-end delivery on a physical Android device.

- [x] Align the device API and FCM payload with Android, enforce approved responder registration and 24-hour leases, and rerun the full 66-test suite on disposable PostgreSQL.
