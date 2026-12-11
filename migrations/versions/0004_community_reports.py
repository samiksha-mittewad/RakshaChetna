"""Add private report metadata and incident contribution deduplication."""

import sqlalchemy as sa
from alembic import op

revision = "0004_community_reports"
down_revision = "0003_community_workflows"
branch_labels = None
depends_on = None

SCHEMA = "raksha_backend"
TABLE = "community_reports"


def upgrade():
    for name, length in (("category", 40), ("description", 500), ("incident_dedup_key", 64)):
        op.add_column(TABLE, sa.Column(name, sa.String(length)), schema=SCHEMA)
    op.create_check_constraint(
        "community_category",
        TABLE,
        "category IN ('harassment','stalking','threatening_behaviour','poor_lighting',"
        "'unsafe_pedestrian_infrastructure','other')",
        schema=SCHEMA,
    )
    op.create_check_constraint(
        "community_incident_privacy",
        TABLE,
        "incident_dedup_key IS NULL OR (source = 'community' AND description IS NULL)",
        schema=SCHEMA,
    )
    op.create_index(
        "ix_community_incident_dedup", TABLE, ["incident_dedup_key"], unique=True, schema=SCHEMA
    )


def downgrade():
    op.drop_index("ix_community_incident_dedup", table_name=TABLE, schema=SCHEMA)
    for name in ("community_incident_privacy", "community_category"):
        op.drop_constraint(name, TABLE, type_="check", schema=SCHEMA)
    for name in ("incident_dedup_key", "description", "category"):
        op.drop_column(TABLE, name, schema=SCHEMA)
