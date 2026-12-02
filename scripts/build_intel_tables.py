#!/usr/bin/env python3
"""
AEGIS-0 Offline IEEE OUI & OpenCelliD SQLite Table Builder
Generates `oui` and `cell_tower` tables inside `aegis_intel.db` for passive RF awareness.

Usage:
  python3 scripts/build_intel_tables.py --db aegis_intel.db --oui oui.csv --cell cell_towers.csv
"""
import argparse
import csv
import sqlite3


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--db", required=True)
    parser.add_argument("--oui", help="IEEE MA-L oui.csv (Assignment,Organization Name)")
    parser.add_argument("--cell", help="OpenCelliD CSV (radio,mcc,net,area,cell,lon,lat,...)")
    args = parser.parse_args()

    conn = sqlite3.connect(args.db)
    cur = conn.cursor()
    cur.execute("""
        CREATE TABLE IF NOT EXISTS oui (
            prefix TEXT PRIMARY KEY,
            vendor TEXT NOT NULL
        )
    """)
    cur.execute("""
        CREATE TABLE IF NOT EXISTS cell_tower (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            radio TEXT NOT NULL,
            mcc INTEGER NOT NULL,
            mnc INTEGER NOT NULL,
            lac INTEGER NOT NULL,
            cid INTEGER NOT NULL,
            lat REAL NOT NULL,
            lon REAL NOT NULL
        )
    """)
    cur.execute("CREATE INDEX IF NOT EXISTS idx_cell_lookup ON cell_tower(mcc, mnc, lac, cid)")

    if args.oui:
        with open(args.oui, "r", encoding="utf-8", errors="ignore") as f:
            reader = csv.DictReader(f)
            rows = []
            for row in reader:
                prefix = (row.get("Assignment") or "").strip().upper()[:6]
                vendor = (row.get("Organization Name") or "").strip()
                if len(prefix) == 6 and vendor:
                    rows.append((prefix, vendor[:120]))
            cur.executemany("INSERT OR REPLACE INTO oui(prefix, vendor) VALUES (?, ?)", rows)
            print(f"Loaded {len(rows)} IEEE OUI vendors.")

    if args.cell:
        with open(args.cell, "r", encoding="utf-8", errors="ignore") as f:
            reader = csv.DictReader(f)
            batch = []
            total = 0
            for row in reader:
                try:
                    batch.append((
                        row["radio"].strip(),
                        int(row["mcc"]),
                        int(row["net"]),
                        int(row["area"]),
                        int(row["cell"]),
                        float(row["lat"]),
                        float(row["lon"]),
                    ))
                except (KeyError, ValueError):
                    continue
                if len(batch) >= 5000:
                    cur.executemany(
                        "INSERT INTO cell_tower(radio, mcc, mnc, lac, cid, lat, lon) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        batch,
                    )
                    total += len(batch)
                    batch.clear()
            if batch:
                cur.executemany(
                    "INSERT INTO cell_tower(radio, mcc, mnc, lac, cid, lat, lon) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    batch,
                )
                total += len(batch)
            print(f"Loaded {total} OpenCelliD towers.")

    conn.commit()
    conn.close()


if __name__ == "__main__":
    main()
