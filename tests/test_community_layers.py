from types import SimpleNamespace

from app.api.v1.community import risk_cell
from scripts.import_osm_infrastructure import normalize


def test_unknown_cell_has_closed_geojson_and_suppresses_count():
    cell = risk_cell(1847, 7387)
    assert cell.geometry.coordinates[0] == [
        (73.87, 18.47),
        (73.88, 18.47),
        (73.88, 18.48),
        (73.87, 18.48),
        (73.87, 18.47),
    ]
    assert cell.observation_count_band == "undisclosed"
    assert cell.observed_risk == "insufficient_data"
    assert cell.contextual_only is True
    assert cell.sources == []


def test_eligible_cell_preserves_aggregate_and_hides_exact_count():
    row = SimpleNamespace(
        observed_risk="high", confidence="moderate", freshness="recent", sources=["community"]
    )
    cell = risk_cell(1847, 7387, row)
    assert cell.observed_risk == "high"
    assert cell.observation_count_band == "threshold_met"
    assert cell.sources == ["community"]


def test_infrastructure_deduplicates_and_clips_to_coverage():
    light = {
        "type": "node",
        "id": 123,
        "lat": 18.47,
        "lon": 73.87,
        "tags": {"highway": "street_lamp"},
    }
    outside = light | {"id": 124, "lat": 18.49}
    assert normalize({"elements": [light, outside, light]}) == [
        {"osm_id": "node/123", "kind": "street_light", "latitude": 18.47, "longitude": 73.87}
    ]
