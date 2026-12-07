import os

import pytest


@pytest.fixture(autouse=True)
def isolate_backend_settings(monkeypatch):
    for name in os.environ:
        if name.upper().startswith("RAKSHA_") or name.upper() == "DATABASE_URL":
            monkeypatch.delenv(name)
