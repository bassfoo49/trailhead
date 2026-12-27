"""Make the phone's routing database and its manifest from a validated network database.

The source is copied, never modified. The copy gets an R-tree over the segments, keyed by
a small integer table because segment ids are text.

    python build_runtime.py NETWORK.sqlite --state WA --version 2026-12-26 --out OUTPUT_DIR
"""
import argparse
import hashlib
import json
import shutil
import sqlite3
from pathlib import Path

import rules
from network import unpack_coords

MANIFEST_FORMAT = 1
RUNTIME_SCHEMA = 2
COLUMNS = ("segment_id, way_id, from_node, to_node, length_m, coords, access_status, highway")


def file_sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def approved_connectors(source, connector, approve):
    """Rows for the individually approved ways only. Nothing is included by default."""
    if not approve:
        return []
    if not connector:
        raise ValueError("--approve needs --connector")
    db = sqlite3.connect(Path(connector).resolve().as_uri() + "?mode=ro", uri=True)
    try:
        built_for = db.execute("SELECT value FROM meta WHERE key='database_sha256'").fetchone()
        if not built_for or built_for[0] != file_sha256(source):
            raise ValueError("the connector layer was built against a different network database")
        rows = []
        for way_id in sorted(set(approve)):
            way = db.execute("SELECT tags, excluded_reason FROM way WHERE way_id=?", (way_id,)).fetchone()
            if not way:
                raise ValueError(f"way {way_id} is not in the connector layer")
            tags = json.loads(way[0])
            label = f"Reviewed connector, OSM way {way_id} (excluded from the network: {way[1]})"
            for r in db.execute(f"SELECT {COLUMNS} FROM segment WHERE way_id=? ORDER BY seq", (way_id,)):
                rows.append(("connector:" + r[0], *r[1:], tags.get("name"), tags.get("surface"),
                             rules.foot_oneway(tags), label))
        return rows
    finally:
        db.close()


def build(source, out_dir, state, version, connector=None, approve=()):
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    name = f"{state.lower()}-routing-{version}"
    target, manifest_path = out_dir / f"{name}.sqlite", out_dir / f"{name}.manifest.json"
    if target.exists() or manifest_path.exists():
        raise FileExistsError(f"{name} already exists in {out_dir}")

    connectors = approved_connectors(source, connector, approve)
    shutil.copyfile(source, target)
    db = sqlite3.connect(target)
    try:
        db.execute("CREATE TABLE segment_key(key INTEGER PRIMARY KEY, segment_id TEXT NOT NULL UNIQUE)")
        db.execute("CREATE VIRTUAL TABLE segment_rtree USING rtree(key, min_lat, max_lat, min_lon, max_lon)")
        probe, count = None, 0
        rows = db.execute("SELECT segment_id, coords FROM segment ORDER BY segment_id")
        for count, (segment_id, blob) in enumerate(rows, 1):
            lats, lons = zip(*unpack_coords(blob))
            box = (min(lats) / 1e7, max(lats) / 1e7, min(lons) / 1e7, max(lons) / 1e7)
            db.execute("INSERT INTO segment_key VALUES(?,?)", (count, segment_id))
            db.execute("INSERT INTO segment_rtree VALUES(?,?,?,?,?)", (count, *box))
            probe = probe or {"segmentId": segment_id, "minLat": box[0], "maxLat": box[1],
                              "minLon": box[2], "maxLon": box[3]}
        if not count:
            raise ValueError("the source has no segments")
        db.execute("CREATE TABLE connector(segment_id TEXT PRIMARY KEY, way_id INTEGER, from_node INTEGER, "
                   "to_node INTEGER, length_m REAL, coords BLOB, access_status TEXT, highway TEXT, name TEXT, "
                   "surface TEXT, foot_oneway TEXT, source TEXT NOT NULL)")
        for key, row in enumerate(connectors, count + 1):
            db.execute("INSERT INTO connector VALUES(?,?,?,?,?,?,?,?,?,?,?,?)", row)
            lats, lons = zip(*unpack_coords(row[5]))
            db.execute("INSERT INTO segment_key VALUES(?,?)", (key, row[0]))
            db.execute("INSERT INTO segment_rtree VALUES(?,?,?,?,?)",
                       (key, min(lats) / 1e7, max(lats) / 1e7, min(lons) / 1e7, max(lons) / 1e7))
        db.executemany("INSERT OR REPLACE INTO meta VALUES(?,?)", [
            ("runtime_schema_version", str(RUNTIME_SCHEMA)), ("state", state), ("database_version", version)])
        db.commit()
        if db.execute("PRAGMA integrity_check").fetchone()[0] != "ok":
            raise ValueError("integrity check failed")
    except BaseException:
        db.close()
        target.unlink()
        raise
    db.close()

    manifest = {"format": MANIFEST_FORMAT, "state": state, "databaseVersion": version,
                "schemaVersion": RUNTIME_SCHEMA, "sizeBytes": target.stat().st_size,
                "sha256": file_sha256(target), "segmentCount": count, "probe": probe,
                "connectorCount": len(connectors)}
    manifest_path.write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    return target, manifest_path


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("source")
    parser.add_argument("--state", required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--connector", help="connector.sqlite from connectors/build_connector.py")
    parser.add_argument("--approve", type=int, action="append", default=[], metavar="WAY_ID",
                        help="include this reviewed connector way; repeat for more")
    args = parser.parse_args()
    print(*build(args.source, args.out, args.state, args.version, args.connector, args.approve), sep="\n")
