#!/usr/bin/env python3
"""
Offline pack builder for AEGIS-0 (`aegis_intel.db`).

Generates a unified read-only SQLite database containing:
  1. `poi` + `poi_rtree` (SQLite R*Tree spatial index for water, hospital, shelter, ham_repeater, pharmacy)
  2. `oui` (IEEE MAC OUI 6-hex prefix -> vendor lookup table)
  3. `cell_tower` (OpenCelliD offline tower registry)

Zero third-party Python dependencies required (uses Python 3 stdlib sqlite3/csv/json).

Usage examples:
  python3 scripts/build_aegis_intel_db.py \
      --output aegis_intel.db \
      --poi-geojson region_pois.geojson \
      --oui-csv oui.csv \
      --cell-csv cell_towers.csv
"""

from __future__ import annotations

import argparse
import csv
import json
import os
import re
import sqlite3
from pathlib import Path
from typing import Iterable, Optional, Tuple


SUPPORTED_CATEGORIES = {
    "water",
    "hospital",
    "shelter",
    "ham_repeater",
    "pharmacy",
    "fuel",
    "trailhead",
}


def init_schema(conn: sqlite3.Connection) -> None:
    cur = conn.cursor()
    cur.executescript(
        """
        PRAGMA journal_mode = OFF;
        PRAGMA synchronous = OFF;
        PRAGMA temp_store = MEMORY;

        DROP TABLE IF EXISTS poi_rtree;
        DROP TABLE IF EXISTS poi;
        DROP TABLE IF EXISTS oui;
        DROP TABLE IF EXISTS cell_tower;

        CREATE TABLE poi (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL,
            category TEXT NOT NULL,
            lat REAL NOT NULL,
            lon REAL NOT NULL
        );

        CREATE INDEX idx_poi_category ON poi(category);

        CREATE VIRTUAL TABLE poi_rtree USING rtree(
            id,
            minLat, maxLat,
            minLon, maxLon
        );

        CREATE TABLE oui (
            prefix TEXT PRIMARY KEY,
            vendor TEXT NOT NULL
        );

        CREATE TABLE cell_tower (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            mcc INTEGER NOT NULL,
            mnc INTEGER NOT NULL,
            lac INTEGER NOT NULL,
            cid INTEGER NOT NULL,
            radio TEXT NOT NULL,
            lat REAL NOT NULL,
            lon REAL NOT NULL
        );

        CREATE INDEX idx_cell_tower_lookup ON cell_tower(mcc, mnc, lac, cid);
        """
    )
    conn.commit()


def normalize_category(raw: Optional[str], props: Optional[dict] = None) -> str:
    val = (raw or "").strip().lower()
    if val in SUPPORTED_CATEGORIES:
        return val
    if props:
        amenity = str(props.get("amenity", "")).strip().lower()
        emergency = str(props.get("emergency", "")).strip().lower()
        natural = str(props.get("natural", "")).strip().lower()
        man_made = str(props.get("man_made", "")).strip().lower()
        if amenity in ("drinking_water", "water_point") or natural == "spring" or man_made == "water_well":
            return "water"
        if amenity in ("hospital", "clinic", "doctors"):
            return "hospital"
        if amenity == "pharmacy":
            return "pharmacy"
        if amenity == "shelter" or emergency == "shelter":
            return "shelter"
        if amenity == "fuel":
            return "fuel"
        if props.get("amateur_radio") or "repeater" in str(props.get("name", "")).lower():
            return "ham_repeater"
    return val or "water"


def _valid_coord(lat: float, lon: float) -> bool:
    return -90.0 <= lat <= 90.0 and -180.0 <= lon <= 180.0


def load_pois_geojson(conn: sqlite3.Connection, geojson_path: Path) -> int:
    with geojson_path.open("r", encoding="utf-8") as fh:
        data = json.load(fh)
    features = data.get("features", [])
    cur = conn.cursor()
    inserted = 0
    for feat in features:
        geom = feat.get("geometry") or {}
        gtype = geom.get("type")
        coords = geom.get("coordinates")
        if not coords:
            continue
        lon: Optional[float] = None
        lat: Optional[float] = None
        if gtype == "Point" and len(coords) >= 2:
            lon, lat = float(coords[0]), float(coords[1])
        elif gtype in ("Polygon", "MultiPolygon"):
            ring = coords[0] if gtype == "Polygon" else coords[0][0]
            if ring:
                lon = sum(pt[0] for pt in ring) / len(ring)
                lat = sum(pt[1] for pt in ring) / len(ring)
        if lat is None or lon is None or not _valid_coord(lat, lon):
            continue
        props = feat.get("properties") or {}
        name = str(props.get("name") or props.get("title") or "Unnamed POI").strip()[:120]
        category = normalize_category(props.get("category"), props)
        cur.execute(
            "INSERT INTO poi(name, category, lat, lon) VALUES (?, ?, ?, ?)",
            (name, category, lat, lon),
        )
        row_id = cur.lastrowid
        cur.execute(
            "INSERT INTO poi_rtree(id, minLat, maxLat, minLon, maxLon) VALUES (?, ?, ?, ?, ?)",
            (row_id, lat, lat, lon, lon),
        )
        inserted += 1
    conn.commit()
    return inserted


def load_pois_csv(conn: sqlite3.Connection, csv_path: Path) -> int:
    """Supports CSV columns: name,category,lat,lon (header names case-insensitive)."""
    cur = conn.cursor()
    inserted = 0
    with csv_path.open("r", encoding="utf-8", newline="") as fh:
        reader = csv.DictReader(fh)
        for row in reader:
            norm = {k.strip().lower(): (v or "").strip() for k, v in row.items() if k}
            try:
                lat = float(norm["lat"])
                lon = float(norm["lon"])
            except (KeyError, ValueError):
                continue
            if not _valid_coord(lat, lon):
                continue
            name = (norm.get("name") or "Unnamed POI")[:120]
            category = normalize_category(norm.get("category"), norm)
            cur.execute(
                "INSERT INTO poi(name, category, lat, lon) VALUES (?, ?, ?, ?)",
                (name, category, lat, lon),
            )
            row_id = cur.lastrowid
            cur.execute(
                "INSERT INTO poi_rtree(id, minLat, maxLat, minLon, maxLon) VALUES (?, ?, ?, ?, ?)",
                (row_id, lat, lat, lon, lon),
            )
            inserted += 1
    conn.commit()
    return inserted


def load_oui_csv(conn: sqlite3.Connection, oui_csv_path: Path) -> int:
    """
    Supports IEEE standard `oui.csv` (`Assignment,Organization Name`) or simplified `prefix,vendor` CSV.
    Normalizes prefix to 6 uppercase hex characters (e.g. `AABBCC`).
    """
    cur = conn.cursor()
    inserted = 0
    hex_re = re.compile(r"[^0-9A-Fa-f]")
    with oui_csv_path.open("r", encoding="utf-8", errors="replace", newline="") as fh:
        reader = csv.DictReader(fh)
        for row in reader:
            norm = {k.strip().lower(): (v or "").strip() for k, v in row.items() if k}
            raw_prefix = norm.get("prefix") or norm.get("assignment") or ""
            vendor = norm.get("vendor") or norm.get("organization name") or ""
            clean_hex = hex_re.sub("", raw_prefix).upper()
            if len(clean_hex) < 6 or not vendor:
                continue
            prefix6 = clean_hex[:6]
            cur.execute(
                "INSERT OR REPLACE INTO oui(prefix, vendor) VALUES (?, ?)",
                (prefix6, vendor[:160]),
            )
            inserted += 1
    conn.commit()
    return inserted


def load_opencellid_csv(
    conn: sqlite3.Connection,
    cell_csv_path: Path,
    bbox: Optional[Tuple[float, float, float, float]] = None,
) -> int:
    """
    Supports OpenCelliD CSV (`radio,mcc,net,area,cell,unit,lon,lat,...`) with or without a header row.
    Optional bbox=(min_lat, max_lat, min_lon, max_lon) filters to regional coverage.
    """
    cur = conn.cursor()
    inserted = 0
    with cell_csv_path.open("r", encoding="utf-8", errors="replace", newline="") as fh:
        sample_line = fh.readline()
        fh.seek(0)
        has_header = "mcc" in sample_line.lower() and "lat" in sample_line.lower()
        if has_header:
            reader: Iterable[dict] = csv.DictReader(fh)
            for row in reader:
                norm = {k.strip().lower(): (v or "").strip() for k, v in row.items() if k}
                try:
                    radio = (norm.get("radio") or "LTE")[:16]
                    mcc = int(norm["mcc"])
                    mnc = int(norm.get("mnc") or norm["net"])
                    lac = int(norm.get("lac") or norm["area"])
                    cid = int(norm.get("cid") or norm["cell"])
                    lon = float(norm["lon"])
                    lat = float(norm["lat"])
                except (KeyError, ValueError):
                    continue
                if not _valid_coord(lat, lon):
                    continue
                if bbox and not (bbox[0] <= lat <= bbox[1] and bbox[2] <= lon <= bbox[3]):
                    continue
                cur.execute(
                    "INSERT INTO cell_tower(mcc, mnc, lac, cid, radio, lat, lon) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    (mcc, mnc, lac, cid, radio, lat, lon),
                )
                inserted += 1
        else:
            raw_reader = csv.reader(fh)
            for cols in raw_reader:
                if len(cols) < 8:
                    continue
                try:
                    radio = cols[0].strip()[:16] or "LTE"
                    mcc = int(cols[1])
                    mnc = int(cols[2])
                    lac = int(cols[3])
                    cid = int(cols[4])
                    lon = float(cols[6])
                    lat = float(cols[7])
                except ValueError:
                    continue
                if not _valid_coord(lat, lon):
                    continue
                if bbox and not (bbox[0] <= lat <= bbox[1] and bbox[2] <= lon <= bbox[3]):
                    continue
                cur.execute(
                    "INSERT INTO cell_tower(mcc, mnc, lac, cid, radio, lat, lon) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    (mcc, mnc, lac, cid, radio, lat, lon),
                )
                inserted += 1
    conn.commit()
    return inserted


def parse_bbox(raw: Optional[str]) -> Optional[Tuple[float, float, float, float]]:
    if not raw:
        return None
    parts = [float(p.strip()) for p in raw.split(",")]
    if len(parts) != 4:
        raise ValueError("--bbox must be minLat,maxLat,minLon,maxLon")
    return parts[0], parts[1], parts[2], parts[3]


def main() -> None:
    parser = argparse.ArgumentParser(description="Build AEGIS-0 offline aegis_intel.db pack")
    parser.add_argument("--output", default="aegis_intel.db", help="Output SQLite DB path")
    parser.add_argument("--poi-geojson", type=Path, help="OSM/Overpass GeoJSON POI file")
    parser.add_argument("--poi-csv", type=Path, help="POI CSV file (name,category,lat,lon)")
    parser.add_argument("--oui-csv", type=Path, help="IEEE OUI CSV file")
    parser.add_argument("--cell-csv", type=Path, help="OpenCelliD CSV file")
    parser.add_argument(
        "--bbox",
        help="Optional regional filter for cell towers: minLat,maxLat,minLon,maxLon",
    )
    args = parser.parse_args()

    out_path = Path(args.output)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    if out_path.exists():
        out_path.unlink()

    bbox = parse_bbox(args.bbox)
    conn = sqlite3.connect(str(out_path))
    try:
        init_schema(conn)
        poi_count = 0
        oui_count = 0
        cell_count = 0
        if args.poi_geojson and args.poi_geojson.exists():
            poi_count += load_pois_geojson(conn, args.poi_geojson)
        if args.poi_csv and args.poi_csv.exists():
            poi_count += load_pois_csv(conn, args.poi_csv)
        if args.oui_csv and args.oui_csv.exists():
            oui_count += load_oui_csv(conn, args.oui_csv)
        if args.cell_csv and args.cell_csv.exists():
            cell_count += load_opencellid_csv(conn, args.cell_csv, bbox=bbox)
        conn.execute("VACUUM")
        print(
            f"Built {out_path} ({os.path.getsize(out_path)} bytes): "
            f"POIs={poi_count}, OUIs={oui_count}, CellTowers={cell_count}"
        )
    finally:
        conn.close()


if __name__ == "__main__":
    main()
