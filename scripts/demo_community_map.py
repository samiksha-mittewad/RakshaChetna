"""Print a synthetic UI fixture. This script never connects to a database or API."""

import json
from types import SimpleNamespace

from app.api.v1.community import risk_cell


def main():
    demo = [
        risk_cell(
            1847,
            7387,
            SimpleNamespace(
                observed_risk="high",
                confidence="moderate",
                freshness="recent",
                sources=["synthetic"],
            ),
        ),
        risk_cell(
            1847,
            7388,
            SimpleNamespace(
                observed_risk="elevated",
                confidence="limited",
                freshness="older",
                sources=["synthetic"],
            ),
        ),
        risk_cell(1848, 7387),
    ]
    print(
        json.dumps(
            {
                "synthetic": True,
                "label": "Synthetic UI demonstration only",
                "cells": [cell.model_dump() for cell in demo],
            },
            indent=2,
        )
    )


if __name__ == "__main__":
    main()
