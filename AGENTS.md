# RakshaChetna backend guidance

- Work on the `backend` branch. Verify the branch and working tree before editing. The Android project is maintained separately.
- Handle routine implementation and verification autonomously. Group requests for private credentials, physical-device checks, and separately authorized external changes.
- Use Python 3.14 and the checked-in requirements. Put runtime packages in `requirements.txt` and development-only packages in `requirements-dev.txt`.
- Keep FastAPI routes under `app/api/v1/`. Use typed Pydantic settings and response models, SQLAlchemy 2 transactions, and Pytest for verification.
- Keep credentials in environment variables or an ignored `.env`. Use placeholder-only examples. Keep passwords, tokens, full database URLs, and sensitive incident data out of logs and responses.
- Verify user access tokens and scope every incident query to the verified UUID. Set the database RLS identity transaction-locally. Preserve stable client IDs for retries. Keep alert delivery status factual and retain owner-only heat maps.
- Use Alembic for application-owned schema changes. Review the target schema, migration ownership, roles, grants, and RLS before baselining. Use disposable PostgreSQL for preliminary rehearsals. Phase 8.5.4 targets the existing Supabase project. Obtain explicit approval before live provisioning, password changes, migrations, or rollback. Review backup and preflight evidence first.
- Qualify backend relations with raksha_backend and catalog SQL with pg_catalog. Keep runtime and migration logins separate. Preserve existing Supabase PUBLIC grants, including TEMP. Use bound parameters for application queries.
- Keep sensor processing, AI inference, speech recognition, multimodal risk fusion, and local emergency behavior on the device and operational offline.
- Run `python -m pip check`, `python -m ruff check .`, `python -m ruff format --check .`, and `python -m pytest -q` with the local virtual environment. Update `DEVELOPMENT_CHECKLIST.md` when work advances.
