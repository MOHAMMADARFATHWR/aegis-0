#!/usr/bin/env python3
"""
AEGIS-0 Offline POI & R-Tree Builder
Converts an OSM GeoJSON export (e.g. from osmium export -f geojson) into
the `poi` + `poi_rtree` SQLite tables consumed by OfflineMapRepo.kt.

Usage:
  osmium tags-filter region.osm.pbf nwr/amenity=hospital,pharmacy,drinking_water,shelter nwr/natural=spring -o pois.osm.pbf
  osmium export pois.osm.pbf -o pois.geojson
  python3 scripts/build_poi_db.py --geojson pois.geojson --out aegis_intel.db
"""
import argparse
import json
import sqlite3

TAG_TO_CATEGORY = {
    ("amenity", "drinking_water"): "water",
    ("natural", "spring"): "water",
    ("amenity", "water_point"): "water",
    ("amenity", "hospital"): "hospital",
    ("amenity", "clinic"): "hospital",
    ("amenity", "pharmacy"): "pharmacy",
    ("amenity", "shelter"): "shelter",
    ("emergency", "assembly_point"): "shelter",
    ("amenity", "fuel"): "fuel",
    ("shop", "supermarket"): "food",
    ("highway", "trailhead"): "trailhead",
    ("man_made", "tower"): "ham_repeater",
}


def classify(props: dict) -> str:
    for (k, v), cat in TAG_TO_CATEGORY.items():
        if props.get(k) == v:
            return cat
    if "ham" in str(props.get("description", "")).lower():
        return "ham_repeater"
    return "shelter"


def centroid(geometry: dict):
    gtype = geometry.get("type")
    coords = geometry.get("coordinates")
    if gtype == "Point":
        return float(coords[1]), float(coords[0])
    if gtype == "Polygon" and coords and coords[0]:
        pts = coords[0]
        lon = sum(p[0] for p in pts) / len(pts)
        lat = sum(p[1] for p in pts) / len(pts)
        return float(lat), float(lon)
    return None


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--geojson", required=True)
    parser.add_argument("--out", required=True)
    args = parser.parse_args()

    conn = sqlite3.connect(args.out)
    cur = conn.cursor()
    cur.execute("""
        CREATE TABLE IF NOT EXISTS poi (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL,
            category TEXT NOT NULL,
            lat REAL NOT NULL,
            lon REAL NOT NULL,
            elevation_m REAL,
            metadata TEXT
        )
    """)
    cur.execute("""
        CREATE VIRTUAL TABLE IF NOT EXISTS poi_rtree USING rtree(
            id, minLat, maxLat, minLon, maxLon
        )
    """)

    with open(args.geojson, "r", encoding="utf-8") as f:
        data = json.load(f)

    inserted = 0
    for feat in data.get("features", []):
        props = feat.get("properties") or {}
        geom = feat.get("geometry") or {}
        pt = centroid(geom)
        if not pt:
            continue
        lat, lon = pt
        category = classify(props)
        name = props.get("name") or f"{category.replace('_', ' ').title()}"
        cur.execute(
            "INSERT INTO poi(name, category, lat, lon, elevation_m, metadata) VALUES (?, ?, ?, ?, ?, ?)",
            (name[:120], category, lat, lon, None, json.dumps(props)[:256]),
        )
        poi_id = cur.lastrowid
        cur.execute(
            "INSERT INTO poi_rtree(id, minLat, maxLat, minLon, maxLon) VALUES (?, ?, ?, ?, ?)",
            (poi_id, lat, lat, lon, lon),
        )
        inserted += 1

    conn.commit()
    conn.close()
    print(f"Built {args.out} with {inserted} R-Tree POIs.")


if __name__ == "__main__":
    main()
