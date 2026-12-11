"""Add profiles, responder coordination and moderated community reports."""

from alembic import op

revision = "0003_community_workflows"
down_revision = "0002_incident_storage"
branch_labels = None
depends_on = None

DDL = (
    """
CREATE TABLE raksha_backend.assistance_requests (
    id UUID NOT NULL,
    owner_id UUID NOT NULL,
    incident_id UUID,
    locality VARCHAR(120) NOT NULL,
    status VARCHAR(12) DEFAULT 'open' NOT NULL,
    responder_id UUID,
    responder_role VARCHAR(24),
    responder_name VARCHAR(120),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    PRIMARY KEY (id),
    FOREIGN KEY (owner_id, incident_id) REFERENCES raksha_backend.incidents (owner_id, id),
    CONSTRAINT help_state CHECK (status IN ('open','accepted','cancelled','completed')),
    CONSTRAINT help_assignment CHECK (
        (status <> 'accepted' OR responder_id IS NOT NULL)
        AND (status <> 'open' OR responder_id IS NULL)),
    CONSTRAINT help_expiration CHECK (expires_at > created_at)
)
    """,
    """
CREATE INDEX ix_help_coverage ON raksha_backend.assistance_requests
    (locality, status, expires_at, id)
    """,
    """
CREATE INDEX ix_help_owner ON raksha_backend.assistance_requests (owner_id, id)
    """,
    """
CREATE INDEX ix_help_responder ON raksha_backend.assistance_requests (responder_id, id)
    """,
    """
CREATE TABLE raksha_backend.community_reports (
    id UUID NOT NULL,
    owner_id UUID NOT NULL,
    lat_cell INTEGER NOT NULL,
    lon_cell INTEGER NOT NULL,
    severity INTEGER NOT NULL,
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    reviewed_at TIMESTAMP WITH TIME ZONE,
    source VARCHAR(24) DEFAULT 'community' NOT NULL,
    provenance VARCHAR(500),
    state VARCHAR(10) DEFAULT 'pending' NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT community_state CHECK (state IN ('pending','approved','rejected')),
    CONSTRAINT community_severity CHECK (severity BETWEEN 1 AND 3),
    CONSTRAINT community_cell CHECK (
        lat_cell BETWEEN -9000 AND 8999 AND lon_cell BETWEEN -18000 AND 17999),
    CONSTRAINT community_source CHECK (source IN ('community','public_dataset')),
    CONSTRAINT community_provenance CHECK (source <> 'public_dataset' OR provenance IS NOT NULL)
)
    """,
    """
CREATE INDEX ix_community_moderation ON raksha_backend.community_reports (state, id)
    """,
    """
CREATE TABLE raksha_backend.privileged_audit (
    id UUID NOT NULL,
    actor_id UUID NOT NULL,
    target_id UUID NOT NULL,
    action VARCHAR(60) NOT NULL,
    subject VARCHAR(36) NOT NULL,
    recorded_at TIMESTAMP WITH TIME ZONE DEFAULT now() NOT NULL,
    PRIMARY KEY (id)
)
    """,
    """
CREATE TABLE raksha_backend.role_applications (
    owner_id UUID NOT NULL,
    role VARCHAR(24) NOT NULL,
    status VARCHAR(12) DEFAULT 'pending' NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    locality VARCHAR(120) NOT NULL,
    organization VARCHAR(160),
    contact VARCHAR(320),
    available BOOLEAN DEFAULT 'false' NOT NULL,
    submitted_at TIMESTAMP WITH TIME ZONE DEFAULT now() NOT NULL,
    PRIMARY KEY (owner_id, role),
    CONSTRAINT role_kind CHECK (role IN ('VOLUNTEER','ORGANIZATION','OFFICIAL_RESPONDER')),
    CONSTRAINT role_state CHECK (status IN ('pending','approved','rejected','suspended')),
    CONSTRAINT role_availability CHECK (
        status = 'pending' OR available = false OR status = 'approved')
)
    """,
    """
CREATE TABLE raksha_backend.user_profiles (
    owner_id UUID NOT NULL,
    full_name VARCHAR(120),
    photo_ref VARCHAR(200),
    birth_date DATE,
    address VARCHAR(300),
    locality VARCHAR(120),
    emergency_info VARCHAR(500),
    monitoring_enabled BOOLEAN,
    share_location_on_sos BOOLEAN,
    allow_community_contribution BOOLEAN,
    PRIMARY KEY (owner_id)
)
    """,
    """
CREATE TABLE raksha_backend.assistance_declines (
    request_id UUID NOT NULL,
    owner_id UUID NOT NULL,
    PRIMARY KEY (request_id, owner_id),
    FOREIGN KEY(request_id) REFERENCES raksha_backend.assistance_requests (id) ON DELETE CASCADE
)
    """,
    """
CREATE TABLE raksha_backend.assistance_locations (
    request_id UUID NOT NULL,
    latitude FLOAT NOT NULL,
    longitude FLOAT NOT NULL,
    PRIMARY KEY (request_id),
    CONSTRAINT help_location_bounds CHECK (
        latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180),
    FOREIGN KEY(request_id) REFERENCES raksha_backend.assistance_requests (id) ON DELETE CASCADE
)
    """,
)

SCHEMA = "raksha_backend"
ACTOR = "nullif(pg_catalog.current_setting('raksha.user_id', true), '')::uuid"
ADMIN = "pg_catalog.current_setting('raksha.is_admin', true) = 'on'"
OWNER = f"owner_id = {ACTOR}"
ELIGIBLE = f"""EXISTS (
    SELECT 1 FROM raksha_backend.role_applications AS r
    WHERE r.owner_id = {ACTOR} AND r.status = 'approved'
    AND r.available AND r.locality = assistance_requests.locality
)"""
ASSIGNED = f"""(responder_id = {ACTOR} AND EXISTS (
    SELECT 1 FROM raksha_backend.role_applications AS r
    WHERE r.owner_id = {ACTOR} AND r.role = assistance_requests.responder_role
    AND r.status = 'approved'
))"""
PARTICIPANT = f"({OWNER} OR {ASSIGNED})"
AVAILABLE = f"""(status = 'open' AND expires_at > pg_catalog.now()
    AND owner_id <> {ACTOR} AND {ELIGIBLE})"""
VISIBLE = f"({PARTICIPANT} OR {AVAILABLE})"


def policy(table, name, command, using=None, check=None):
    sql = f"CREATE POLICY {name} ON {SCHEMA}.{table} FOR {command} TO raksha_runtime"
    if using:
        sql += f" USING ({using})"
    if check:
        sql += f" WITH CHECK ({check})"
    op.execute(sql)


def upgrade():
    for statement in DDL:
        op.execute(statement)

    op.execute(
        "ALTER TABLE raksha_backend.incident_evidence ADD COLUMN recording_origin varchar(9)"
    )
    op.execute("ALTER TABLE raksha_backend.incident_evidence ADD COLUMN duration_ms integer")
    op.execute(
        "ALTER TABLE raksha_backend.incident_evidence ADD COLUMN activation_reason varchar(160)"
    )
    op.execute("""
        ALTER TABLE raksha_backend.incident_evidence ADD CONSTRAINT evidence_recording
        CHECK ((recording_origin IS NULL OR recording_origin IN ('manual','automatic'))
               AND (duration_ms IS NULL OR duration_ms BETWEEN 1 AND 86400000))
    """)
    table_grants = {
        "user_profiles": "SELECT, INSERT, UPDATE",
        "role_applications": "SELECT, INSERT, UPDATE (status, available)",
        "privileged_audit": "INSERT",
        "assistance_requests": (
            "SELECT, INSERT, UPDATE (status, responder_id, responder_role, responder_name)"
        ),
        "assistance_locations": "SELECT, INSERT, DELETE",
        "assistance_declines": "SELECT, INSERT",
        "community_reports": "SELECT, INSERT, UPDATE (state, reviewed_at)",
    }
    for table, privileges in table_grants.items():
        op.execute(f"ALTER TABLE {SCHEMA}.{table} ENABLE ROW LEVEL SECURITY")
        op.execute(f"GRANT {privileges} ON {SCHEMA}.{table} TO raksha_runtime")

    policy("user_profiles", "profile_self", "ALL", OWNER, OWNER)
    policy("role_applications", "roles_read", "SELECT", f"{OWNER} OR {ADMIN}")
    policy("role_applications", "roles_apply", "INSERT", check=f"{OWNER} AND status='pending'")
    policy(
        "role_applications",
        "roles_review",
        "UPDATE",
        f"{ADMIN} AND NOT ({OWNER})",
        f"{ADMIN} AND NOT ({OWNER})",
    )
    # SECURITY INVOKER application code can only update availability for an approved role.
    # The trigger below additionally prevents users from changing a status through this policy.
    policy(
        "role_applications",
        "roles_availability",
        "UPDATE",
        f"{OWNER} AND status='approved'",
        f"{OWNER} AND status='approved'",
    )
    op.execute("""
        CREATE FUNCTION raksha_backend.guard_role_update() RETURNS trigger
        LANGUAGE plpgsql SET search_path = pg_catalog AS $$
        BEGIN
            IF NEW.status IS DISTINCT FROM OLD.status
               AND (current_setting('raksha.is_admin', true) IS DISTINCT FROM 'on'
                    OR OLD.owner_id = nullif(current_setting('raksha.user_id', true),'')::uuid)
            THEN RAISE EXCEPTION 'Role status update forbidden' USING ERRCODE = '42501';
            END IF;
            RETURN NEW;
        END $$
    """)
    op.execute("""
        CREATE TRIGGER guard_role_update BEFORE UPDATE ON raksha_backend.role_applications
        FOR EACH ROW EXECUTE FUNCTION raksha_backend.guard_role_update()
    """)
    op.execute("REVOKE EXECUTE ON FUNCTION raksha_backend.guard_role_update() FROM PUBLIC")
    policy("privileged_audit", "audit_insert", "INSERT", check=f"{ADMIN} AND actor_id = {ACTOR}")
    policy("assistance_requests", "help_read", "SELECT", VISIBLE)
    policy(
        "assistance_requests",
        "help_submit",
        "INSERT",
        check=f"{OWNER} AND status='open' AND responder_id IS NULL",
    )
    policy("assistance_requests", "help_transition", "UPDATE", VISIBLE, PARTICIPANT)
    policy(
        "assistance_locations",
        "location_assigned",
        "SELECT",
        f"""EXISTS (
        SELECT 1 FROM raksha_backend.assistance_requests AS r
        LEFT JOIN raksha_backend.role_applications AS a
          ON a.owner_id=r.responder_id AND a.role=r.responder_role
        WHERE r.id=request_id AND (r.owner_id={ACTOR} OR
          (r.responder_id={ACTOR} AND a.status='approved'
           AND r.status='accepted' AND r.expires_at>pg_catalog.now()))
    )""",
    )
    own_request = f"""EXISTS (SELECT 1 FROM raksha_backend.assistance_requests AS r
        WHERE r.id=request_id AND r.owner_id={ACTOR})"""
    policy("assistance_locations", "location_submit", "INSERT", check=own_request)
    policy("assistance_locations", "location_remove", "DELETE", own_request)
    policy("assistance_declines", "decline_read", "SELECT", OWNER)
    policy("assistance_declines", "decline_write", "INSERT", check=OWNER)
    policy("community_reports", "report_read", "SELECT", f"{OWNER} OR {ADMIN}")
    policy(
        "community_reports",
        "report_submit",
        "INSERT",
        check=f"{OWNER} AND state='pending' AND (source='community' OR {ADMIN})",
    )
    policy(
        "community_reports",
        "report_review",
        "UPDATE",
        f"{ADMIN} AND NOT ({OWNER})",
        f"{ADMIN} AND NOT ({OWNER})",
    )
    op.execute("""
        CREATE FUNCTION raksha_backend.community_aggregate()
        RETURNS TABLE(lat_cell integer, lon_cell integer, observed_risk text,
                      confidence text, freshness text, sources text[])
        LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog AS $$
            WITH approved AS (
                SELECT r.*, (current_timestamp AT TIME ZONE 'UTC')::date AS day
                FROM raksha_backend.community_reports AS r
                WHERE r.state='approved'
                AND r.reviewed_at < date_trunc('day',current_timestamp,'UTC')
                AND r.occurred_at >= date_trunc('day',current_timestamp,'UTC') - interval '90 days'
                AND r.occurred_at < date_trunc('day',current_timestamp,'UTC')
            ), independent AS (
                SELECT a.lat_cell, a.lon_cell, a.source,
                    CASE WHEN a.source='community' THEN a.owner_id ELSE a.id END AS contributor,
                    max(a.severity * CASE
                        WHEN a.day - (a.occurred_at AT TIME ZONE 'UTC')::date <= 14 THEN 1.0
                        WHEN a.day - (a.occurred_at AT TIME ZONE 'UTC')::date <= 45 THEN 0.65
                        ELSE 0.35 END) AS weight,
                    min(a.day - (a.occurred_at AT TIME ZONE 'UTC')::date) AS newest_days
                FROM approved a GROUP BY 1,2,3,4
            ), source_cells AS (
                SELECT i.lat_cell,i.lon_cell,i.source,
                       count(*) AS sample_count,sum(i.weight) AS score,
                       min(i.newest_days) AS newest_days
                FROM independent i GROUP BY 1,2,3 HAVING count(*) >= 5
            )
            SELECT c.lat_cell,c.lon_cell,
                CASE WHEN sum(c.score)>=12 THEN 'high' ELSE 'elevated' END,
                CASE WHEN sum(c.sample_count)>=10 THEN 'moderate' ELSE 'limited' END,
                CASE WHEN min(c.newest_days)<=14 THEN 'recent' ELSE 'older' END,
                array_agg(c.source ORDER BY c.source)
            FROM source_cells c GROUP BY 1,2
        $$
    """)
    op.execute("REVOKE EXECUTE ON FUNCTION raksha_backend.community_aggregate() FROM PUBLIC")
    op.execute("GRANT EXECUTE ON FUNCTION raksha_backend.community_aggregate() TO raksha_runtime")


def downgrade():
    op.execute("DROP FUNCTION raksha_backend.community_aggregate()")
    for table in (
        "community_reports",
        "assistance_declines",
        "assistance_locations",
        "assistance_requests",
        "privileged_audit",
        "role_applications",
        "user_profiles",
    ):
        op.drop_table(table, schema=SCHEMA)
    op.execute("DROP FUNCTION raksha_backend.guard_role_update()")
    op.execute("""
        ALTER TABLE raksha_backend.incident_evidence DROP CONSTRAINT evidence_recording,
        DROP COLUMN activation_reason, DROP COLUMN duration_ms, DROP COLUMN recording_origin
    """)
