"""Refresh the separate Bibvewadi infrastructure snapshot at most daily."""

import argparse
import json
from datetime import UTC, datetime, timedelta
from pathlib import Path
from xml.etree import ElementTree

import httpx

BOUNDS = (18.45, 73.84, 18.49, 73.89)
SOURCES = (
    "https://overpass-api.de/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter",
    "https://overpass.private.coffee/api/interpreter",
)
SELECTORS = {
    "street_light": 'node["highway"="street_lamp"]',
    "police": 'nwr["amenity"="police"]',
    "hospital": 'nwr["amenity"="hospital"]',
    "pedestrian": 'way["highway"~"^(footway|pedestrian|steps|path)$"]',
    "road": 'way["highway"~"^(primary|secondary|tertiary)$"]',
}
SNAPSHOT = Path(__file__).parents[1] / "app" / "data" / "bibvewadi-osm.json"


def normalize(payload):
    features = {}
    south, west, north, east = BOUNDS
    for element in payload["elements"]:
        tags = element["tags"]
        kind = tags.get("amenity")
        if tags.get("highway") == "street_lamp":
            kind = "street_light"
        elif tags.get("highway") in {"primary", "secondary", "tertiary"}:
            kind = "road"
        elif tags.get("highway") in {"footway", "pedestrian", "steps", "path"}:
            kind = "pedestrian"
        if kind not in SELECTORS:
            continue
        position = element.get("center", element)
        lat, lon = float(position["lat"]), float(position["lon"])
        if not (south <= lat < north and west <= lon < east):
            continue
        osm_id = f"{element['type']}/{int(element['id'])}"
        features[osm_id] = {"osm_id": osm_id, "kind": kind, "latitude": lat, "longitude": lon}
    return [features[key] for key in sorted(features)]


OSM_MAP = "https://api.openstreetmap.org/api/0.6/map"


def fetch_map(client, tile):
    south, west, north, east = tile
    bbox = ",".join(map(str, (west, south, east, north)))
    body = bytearray()
    with client.stream("GET", OSM_MAP, params={"bbox": bbox}) as response:
        response.raise_for_status()
        for chunk in response.iter_bytes():
            body.extend(chunk)
            if len(body) > 32 * 1024 * 1024:
                raise ValueError("OSM response exceeded the size limit")
    root = ElementTree.fromstring(body)
    if root.tag != "osm":
        raise ValueError("Unexpected OSM document")
    points = {
        node.attrib["id"]: (float(node.attrib["lat"]), float(node.attrib["lon"]))
        for node in root.findall("node")
    }
    ways = {
        way.attrib["id"]: [ref.attrib["ref"] for ref in way.findall("nd")]
        for way in root.findall("way")
    }
    elements = []
    for item in root:
        tags = {tag.attrib["k"]: tag.attrib["v"] for tag in item.findall("tag")}
        if not {"highway", "amenity"} & tags.keys():
            continue
        if item.tag == "node":
            refs = [item.attrib["id"]]
        elif item.tag == "way":
            refs = ways[item.attrib["id"]]
        elif item.tag == "relation":
            refs = [
                ref
                for member in item.findall("member")
                if member.attrib["type"] == "way"
                for ref in ways.get(member.attrib["ref"], [])
            ]
        else:
            continue
        coordinates = [points[ref] for ref in refs if ref in points]
        if not coordinates or any(ref not in points for ref in refs):
            continue
        latitudes, longitudes = zip(*coordinates, strict=True)
        elements.append(
            {
                "type": item.tag,
                "id": item.attrib["id"],
                "tags": tags,
                "lat": (min(latitudes) + max(latitudes)) / 2,
                "lon": (min(longitudes) + max(longitudes)) / 2,
            }
        )
    return elements


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=SNAPSHOT)
    parser.add_argument(
        "--osm-map", action="store_true", help="Use bounded OSM Map API tile exports"
    )
    args = parser.parse_args()
    path = args.output
    now = datetime.now(UTC)
    if path.exists():
        cached = json.loads(path.read_text(encoding="utf-8"))
        if now - datetime.fromisoformat(cached["retrieved_at"]) < timedelta(days=1):
            print("Using the cached infrastructure snapshot.")
            return
    south, west, north, east = BOUNDS
    middle = (west + east) / 2
    tiles = ((south, west, north, middle), (south, middle, north, east))
    central_latitude = (south + north) / 2
    map_tiles = [
        (bottom, left, top, right)
        for _, left, _, right in tiles
        for bottom, top in ((south, central_latitude), (central_latitude, north))
    ]
    elements, sources, source_dates = [], [], []
    with httpx.Client(timeout=30, trust_env=False) as client:
        if args.osm_map:
            elements = [element for tile in map_tiles for element in fetch_map(client, tile)]
            sources = [OSM_MAP]
        for tile in () if args.osm_map else tiles:
            bbox = ",".join(map(str, tile))
            query = "[out:json][timeout:20];("
            query += "".join(f"{selector}({bbox});" for selector in SELECTORS.values())
            query += ");out center;"
            for source in SOURCES:
                try:
                    response = client.get(source, params={"data": query})
                    response.raise_for_status()
                    payload = response.json()
                    if payload.get("remark") or not isinstance(payload.get("elements"), list):
                        raise ValueError("Incomplete Overpass response")
                    observed = datetime.fromisoformat(payload["osm3s"]["timestamp_osm_base"])
                    elements.extend(payload["elements"])
                    sources.append(source)
                    source_dates.append(observed)
                    break
                except httpx.HTTPError, ValueError, KeyError:
                    continue
            else:
                raise SystemExit("No complete response for a pilot tile; existing cache preserved.")
    features = normalize({"elements": elements})
    snapshot = {
        "bounds": BOUNDS,
        "source": sources[0],
        "source_endpoints": sorted(set(sources)),
        "attribution": "\u00a9 OpenStreetMap contributors",
        "license_url": "https://www.openstreetmap.org/copyright",
        "source_as_of": min(source_dates).isoformat() if source_dates else None,
        "retrieved_at": now.isoformat(),
        "features": features,
    }
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix(".tmp")
    temporary.write_text(json.dumps(snapshot, ensure_ascii=True, indent=2) + "\n", encoding="utf-8")
    temporary.replace(path)
    print(f"Imported {len(features)} infrastructure features.")


if __name__ == "__main__":
    main()
