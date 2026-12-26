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

from network import unpack_coords

MANIFEST_FORMAT = 1
RUNTIME_SCHEMA = 1


def build(source, out_dir, state, version):
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    name = f"{state.lower()}-routing-{version}"
    target, manifest_path = out_dir / f"{name}.sqlite", out_dir / f"{name}.manifest.json"
    if target.exists() or manifest_path.exists():
        raise FileExistsError(f"{name} already exists in {out_dir}")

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

    digest = hashlib.sha256()
    with open(target, "rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            digest.update(block)
    manifest = {"format": MANIFEST_FORMAT, "state": state, "databaseVersion": version,
                "schemaVersion": RUNTIME_SCHEMA, "sizeBytes": target.stat().st_size,
                "sha256": digest.hexdigest(), "segmentCount": count, "probe": probe}
    manifest_path.write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    return target, manifest_path


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("source")
    parser.add_argument("--state", required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--out", required=True)
    args = parser.parse_args()
    print(*build(args.source, args.out, args.state, args.version), sep="\n")
