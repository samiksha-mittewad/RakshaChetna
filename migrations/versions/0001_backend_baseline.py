"""Track the baseline of the separately provisioned backend schema."""

revision = "0001_backend_baseline"
down_revision = None
branch_labels = None
depends_on = None


def upgrade() -> None:
    """Record the baseline. The provisioner owns schema and role creation."""


def downgrade() -> None:
    """Remove the revision marker while retaining the provisioned schema."""
