"""Add private device bindings and a bounded assistance push outbox."""

import sqlalchemy as sa
from alembic import op

revision = "0005_assistance_push"
down_revision = "0004_community_reports"
branch_labels = None
depends_on = None

SCHEMA = "raksha_backend"
FUNCTIONS = {
    "push_register": (
        "uuid, text, uuid",
        "p_id uuid, p_token text, p_binding uuid",
        "boolean",
        """
        DECLARE actor uuid := nullif(current_setting('raksha.user_id', true), '')::uuid;
        BEGIN
            IF actor IS NULL OR length(p_token) NOT BETWEEN 1 AND 1024 THEN RETURN false; END IF;
            PERFORM pg_advisory_xact_lock(hashtextextended('raksha:push:register', 0));
            IF NOT EXISTS (SELECT FROM raksha_backend.role_applications a WHERE a.owner_id=actor
                           AND a.status='approved') THEN RETURN NULL; END IF;
            IF EXISTS (SELECT FROM raksha_backend.push_devices d WHERE d.binding_id=p_binding
                       AND (d.owner_id<>actor OR d.installation_id<>p_id))
                THEN RETURN false; END IF;
            IF (SELECT count(*) FROM raksha_backend.push_devices d WHERE d.owner_id=actor
                AND d.installation_id<>p_id AND d.token<>p_token AND d.expires_at>now())
                >= 20 THEN RETURN false; END IF;
            DELETE FROM raksha_backend.push_devices d
                WHERE d.token=p_token AND d.installation_id<>p_id;
            INSERT INTO raksha_backend.push_devices AS d
                (installation_id, owner_id, generation, token, expires_at, binding_id)
                VALUES(p_id, actor, gen_random_uuid(), p_token, now()+interval '24 hours',
                       p_binding)
            ON CONFLICT (installation_id) DO UPDATE SET
                owner_id=actor, token=p_token, expires_at=now()+interval '24 hours',
                binding_id=p_binding,
                generation=CASE WHEN d.owner_id=actor AND d.token=p_token
                                 AND d.binding_id=p_binding AND d.expires_at>now()
                                THEN d.generation ELSE gen_random_uuid() END;
            RETURN true;
        END;
        """,
    ),
    "push_unregister": (
        "uuid",
        "p_id uuid",
        "void",
        """
        BEGIN
            DELETE FROM raksha_backend.push_devices d WHERE d.installation_id=p_id
                AND d.owner_id=nullif(current_setting('raksha.user_id', true), '')::uuid;
        END;
        """,
    ),
    "push_enqueue": (
        "",
        "",
        "trigger",
        """
        BEGIN
            INSERT INTO raksha_backend.push_deliveries
            SELECT NEW.id, d.installation_id, d.generation, 'pending', 0, now()
            FROM raksha_backend.push_devices d
            WHERE d.owner_id<>NEW.owner_id AND d.expires_at>now()
            AND EXISTS (
                SELECT FROM raksha_backend.role_applications a WHERE a.owner_id=d.owner_id
                AND a.status='approved' AND a.available AND a.locality=NEW.locality
            )
            ON CONFLICT DO NOTHING;
            RETURN NEW;
        END;
        """,
    ),
    "push_claim": (
        "",
        "",
        """TABLE(request_id uuid, installation_id uuid, generation uuid, token text,
                 binding_id uuid, attempts integer, expires_at timestamptz)""",
        """
        BEGIN
            RETURN QUERY
            WITH next_job AS (
                SELECT q.request_id, q.installation_id, d.token::text AS target_token, d.binding_id,
                    least(r.expires_at,d.expires_at) AS expires_at
                FROM raksha_backend.push_deliveries q
                JOIN raksha_backend.assistance_requests r ON r.id=q.request_id
                JOIN raksha_backend.push_devices d ON d.installation_id=q.installation_id
                    AND d.generation=q.generation
                WHERE q.state='pending' AND q.available_at<=now() AND q.attempts<3
                    AND r.status='open' AND r.expires_at>now()
                    AND d.expires_at>now()
                    AND EXISTS (
                        SELECT FROM raksha_backend.role_applications a WHERE a.owner_id=d.owner_id
                        AND a.status='approved' AND a.available AND a.locality=r.locality
                    )
                    AND NOT EXISTS (
                        SELECT FROM raksha_backend.assistance_declines x WHERE x.request_id=r.id
                        AND x.owner_id=d.owner_id
                    )
                ORDER BY q.available_at, q.request_id, q.installation_id
                LIMIT 1 FOR UPDATE OF q SKIP LOCKED
            )
            UPDATE raksha_backend.push_deliveries q
                SET attempts=q.attempts+1, available_at=now()+interval '2 minutes'
                FROM next_job j
                WHERE q.request_id=j.request_id AND q.installation_id=j.installation_id
                RETURNING q.request_id, q.installation_id, q.generation, j.target_token,
                    j.binding_id, q.attempts, j.expires_at;
        END;
        """,
    ),
    "push_finish": (
        "uuid, uuid, uuid, integer, text",
        "p_request uuid, p_id uuid, p_gen uuid, p_attempt integer, p_result text",
        "void",
        """
        BEGIN
            UPDATE raksha_backend.push_deliveries q
            SET state=CASE WHEN p_result='accepted' THEN 'accepted'
                           WHEN p_result='retry' AND p_attempt<3 THEN 'pending'
                           ELSE 'failed' END,
                available_at=now()+make_interval(secs => 30*p_attempt)
            WHERE q.request_id=p_request AND q.installation_id=p_id AND q.generation=p_gen
                AND q.attempts=p_attempt AND q.state='pending';
            IF FOUND AND p_result='invalid' THEN
                DELETE FROM raksha_backend.push_devices d WHERE d.installation_id=p_id
                    AND d.generation=p_gen;
            END IF;
        END;
        """,
    ),
    "push_status": (
        "uuid",
        "p_request uuid",
        "text",
        """
        BEGIN
            IF NOT EXISTS (SELECT FROM raksha_backend.assistance_requests r WHERE r.id=p_request
                           AND r.owner_id=nullif(current_setting('raksha.user_id', true),'')::uuid)
            THEN RETURN NULL; END IF;
            IF EXISTS (SELECT FROM raksha_backend.push_deliveries q WHERE q.request_id=p_request
                       AND q.state='accepted') THEN RETURN 'provider_accepted'; END IF;
            RETURN 'no_provider_acceptance';
        END;
        """,
    ),
    "push_prune": (
        "",
        "",
        "void",
        """
        BEGIN
            DELETE FROM raksha_backend.push_devices WHERE expires_at<=now();
            DELETE FROM raksha_backend.push_deliveries q USING raksha_backend.assistance_requests r
            WHERE q.request_id=r.id AND r.expires_at<now()-interval '7 days';
        END;
        """,
    ),
}


def upgrade():
    op.create_table(
        "push_devices",
        sa.Column("installation_id", sa.Uuid(), primary_key=True),
        sa.Column("owner_id", sa.Uuid(), nullable=False),
        sa.Column("generation", sa.Uuid(), nullable=False),
        sa.Column("binding_id", sa.Uuid(), unique=True, nullable=False),
        sa.Column("token", sa.String(1024), unique=True, nullable=False),
        sa.Column("expires_at", sa.DateTime(timezone=True), nullable=False),
        schema=SCHEMA,
    )
    op.create_index("ix_push_devices_owner", "push_devices", ["owner_id"], schema=SCHEMA)
    op.create_table(
        "push_deliveries",
        sa.Column(
            "request_id",
            sa.Uuid(),
            sa.ForeignKey(f"{SCHEMA}.assistance_requests.id", ondelete="CASCADE"),
            primary_key=True,
        ),
        sa.Column("installation_id", sa.Uuid(), primary_key=True),
        sa.Column("generation", sa.Uuid(), nullable=False),
        sa.Column("state", sa.String(16), nullable=False),
        sa.Column("attempts", sa.Integer(), nullable=False),
        sa.Column("available_at", sa.DateTime(timezone=True), nullable=False),
        schema=SCHEMA,
    )
    op.create_index(
        "ix_push_deliveries_queue", "push_deliveries", ["state", "available_at"], schema=SCHEMA
    )
    for table in ("push_devices", "push_deliveries"):
        op.execute(f"ALTER TABLE {SCHEMA}.{table} ENABLE ROW LEVEL SECURITY")
    for name, (signature, args, returns, body) in FUNCTIONS.items():
        op.execute(
            f"CREATE FUNCTION {SCHEMA}.{name}({args}) RETURNS {returns} "
            "LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog, pg_temp "
            f"AS $push${body}$push$"
        )
        op.execute(f"REVOKE EXECUTE ON FUNCTION {SCHEMA}.{name}({signature}) FROM PUBLIC")
        if name != "push_enqueue":
            op.execute(f"GRANT EXECUTE ON FUNCTION {SCHEMA}.{name}({signature}) TO raksha_runtime")
    op.execute(
        f"CREATE TRIGGER assistance_push_enqueue AFTER INSERT ON {SCHEMA}.assistance_requests "
        f"FOR EACH ROW EXECUTE FUNCTION {SCHEMA}.push_enqueue()"
    )


def downgrade():
    op.execute(f"DROP TRIGGER assistance_push_enqueue ON {SCHEMA}.assistance_requests")
    for name, (signature, *_rest) in reversed(FUNCTIONS.items()):
        op.execute(f"DROP FUNCTION {SCHEMA}.{name}({signature})")
    op.drop_table("push_deliveries", schema=SCHEMA)
    op.drop_table("push_devices", schema=SCHEMA)
