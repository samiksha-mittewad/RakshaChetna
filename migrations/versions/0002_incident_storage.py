"""Add owner-scoped incident, evidence metadata and alert intent tables."""

from alembic import op

revision = "0002_incident_storage"
down_revision = "0001_backend_baseline"
branch_labels = None
depends_on = None

TABLES = ("incidents", "incident_evidence", "emergency_alerts")


def upgrade() -> None:
    op.execute("""
        CREATE TABLE raksha_backend.incidents (
            owner_id uuid NOT NULL, id uuid NOT NULL, kind varchar(8) NOT NULL,
            occurred_at timestamptz NOT NULL, received_at timestamptz DEFAULT now() NOT NULL,
            risk_level varchar(8) NOT NULL, latitude double precision, longitude double precision,
            detection_summary varchar(500), status varchar(8) NOT NULL, deleted_at timestamptz,
            payload_hash varchar(64) NOT NULL, PRIMARY KEY (owner_id, id),
            CONSTRAINT incident_kind CHECK (kind IN ('incident', 'sos')),
            CONSTRAINT incident_risk CHECK (
                risk_level IN ('unknown', 'low', 'medium', 'high', 'critical')
            ),
            CONSTRAINT incident_status CHECK (status IN ('open', 'resolved')),
            CONSTRAINT incident_location CHECK (
                (latitude IS NULL AND longitude IS NULL) OR
                (latitude IS NOT NULL AND longitude IS NOT NULL AND
                 latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180)
            )
        )
    """)
    op.execute("""
        CREATE TABLE raksha_backend.incident_evidence (
            owner_id uuid NOT NULL, id uuid NOT NULL, incident_id uuid NOT NULL,
            media_type varchar(32) NOT NULL, size_bytes integer NOT NULL,
            sha256 varchar(64) NOT NULL, captured_at timestamptz NOT NULL,
            deleted_at timestamptz, payload_hash varchar(64) NOT NULL,
            PRIMARY KEY (owner_id, id),
            FOREIGN KEY (owner_id, incident_id)
                REFERENCES raksha_backend.incidents (owner_id, id) ON DELETE CASCADE,
            CONSTRAINT evidence_size CHECK (size_bytes BETWEEN 1 AND 104857600)
        )
    """)
    op.execute("""
        CREATE TABLE raksha_backend.emergency_alerts (
            owner_id uuid NOT NULL, id uuid NOT NULL, incident_id uuid NOT NULL,
            channel varchar(8) NOT NULL, delivery_status varchar(16) NOT NULL,
            recorded_at timestamptz DEFAULT now() NOT NULL, payload_hash varchar(64) NOT NULL,
            PRIMARY KEY (owner_id, id),
            FOREIGN KEY (owner_id, incident_id)
                REFERENCES raksha_backend.incidents (owner_id, id) ON DELETE CASCADE,
            CONSTRAINT alert_channel CHECK (channel IN ('sms', 'call', 'push')),
            CONSTRAINT alert_delivery_status CHECK (delivery_status = 'not_sent')
        )
    """)
    op.execute("""
        CREATE INDEX ix_incidents_owner_occurred ON raksha_backend.incidents
        (owner_id, occurred_at, id)
    """)
    op.execute("""
        CREATE INDEX ix_evidence_parent ON raksha_backend.incident_evidence
        (owner_id, incident_id, id)
    """)
    op.execute("""
        CREATE INDEX ix_alert_parent ON raksha_backend.emergency_alerts
        (owner_id, incident_id, id)
    """)
    # Shared DB login receives the verified owner only for the current transaction.
    owner = "owner_id = nullif(pg_catalog.current_setting('raksha.user_id', true), '')::uuid"
    for table in TABLES:
        qualified = f"raksha_backend.{table}"
        op.execute(f"ALTER TABLE {qualified} ENABLE ROW LEVEL SECURITY")
        op.execute(f"""
            CREATE POLICY runtime_owner ON {qualified} TO raksha_runtime
            USING ({owner}) WITH CHECK ({owner})
        """)
        op.execute(f"GRANT SELECT, INSERT ON TABLE {qualified} TO raksha_runtime")
    op.execute("""
        GRANT UPDATE (status, deleted_at, latitude, longitude, detection_summary)
        ON TABLE raksha_backend.incidents TO raksha_runtime
    """)
    op.execute("""
        GRANT UPDATE (deleted_at) ON TABLE raksha_backend.incident_evidence TO raksha_runtime
    """)


def downgrade() -> None:
    for table in reversed(TABLES):
        op.drop_table(table, schema="raksha_backend")
