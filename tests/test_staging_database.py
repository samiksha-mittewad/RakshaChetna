import pytest

from scripts import staging_database


def test_staging_target_refuses_existing_project(tmp_path, monkeypatch):
    ref = "a" * 20
    monkeypatch.setattr(staging_database, "ROOT", tmp_path)
    monkeypatch.setattr(staging_database, "existing_project_refs", lambda: {ref})
    (tmp_path / ".env.staging").write_text(
        f"STAGING_PROJECT_REF={ref}\nSTAGING_POOLER_HOST=fixture.pooler.supabase.com\n",
        encoding="utf-8",
    )

    with pytest.raises(ValueError, match="distinct"):
        staging_database.staging_target()


def test_staging_plan_renders_without_credentials_or_network(tmp_path, capsys, monkeypatch):
    def unexpected_prompt(message):
        pytest.fail("Offline plan prompted for a password")

    monkeypatch.setattr(staging_database.getpass, "getpass", unexpected_prompt)
    assert staging_database.verify_or_migrate(
        "plan", "a" * 20, "fixture.pooler.supabase.com", tmp_path / "root.crt"
    )
    output = capsys.readouterr().out
    assert "CREATE TABLE raksha_backend.alembic_version" in output
    assert "0001_backend_baseline" in output
    assert "fixture.pooler.supabase.com" not in output
