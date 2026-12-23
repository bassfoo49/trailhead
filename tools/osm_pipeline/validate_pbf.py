#!/usr/bin/env python3
"""Check an OSM PBF and write a report. Reads every object; builds no topology."""
import argparse
import hashlib
import json
import sys
from datetime import datetime, timezone
from importlib.metadata import version
from pathlib import Path

import osmium


def digest(path, name):
    h = hashlib.new(name)
    with path.open("rb") as f:
        while chunk := f.read(1024 * 1024):
            h.update(chunk)
    return h.hexdigest()


def validate(pbf, source_url, md5_file, report):
    if not pbf.is_file():
        raise RuntimeError(f"file not found: {pbf} (did the download fail?)")

    report["size_bytes"] = pbf.stat().st_size
    report["sha256"] = digest(pbf, "sha256")

    fields = md5_file.read_text().split()
    if not fields:
        raise RuntimeError("MD5 file is empty")
    report["md5_expected"] = fields[0].lower()
    report["md5_actual"] = digest(pbf, "md5")
    if report["md5_actual"] != report["md5_expected"]:
        raise RuntimeError("MD5 does not match the Geofabrik checksum")

    with osmium.io.Reader(str(pbf)) as reader:
        header = reader.header()
        report["replication_timestamp"] = header.get("osmosis_replication_timestamp") or None
        report["generator"] = header.get("generator") or None

    counts = {"nodes": 0, "ways": 0, "relations": 0}
    for obj in osmium.FileProcessor(str(pbf)):
        if obj.is_node():
            counts["nodes"] += 1
        elif obj.is_way():
            counts["ways"] += 1
        elif obj.is_relation():
            counts["relations"] += 1
    report["counts"] = counts
    if not all(counts.values()):
        raise RuntimeError(f"expected nodes, ways and relations, got {counts}")


def main():
    p = argparse.ArgumentParser()
    p.add_argument("pbf", type=Path)
    p.add_argument("--source-url", required=True)
    p.add_argument("--md5-file", type=Path, required=True)
    p.add_argument("--out-dir", type=Path, default=Path("report"))
    a = p.parse_args()

    report = {
        "status": "FAIL",
        "checked_at_utc": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "source_url": a.source_url,
        "attribution": "(c) OpenStreetMap contributors, ODbL 1.0; extract by Geofabrik",
        "library": f"pyosmium {version('osmium')}",
    }
    try:
        validate(a.pbf, a.source_url, a.md5_file, report)
        report["status"] = "PASS"
    except Exception as e:  # any failure must still produce a report
        report["error"] = f"{type(e).__name__}: {e}"

    a.out_dir.mkdir(parents=True, exist_ok=True)
    (a.out_dir / "validation.json").write_text(json.dumps(report, indent=2) + "\n")
    rows = "\n".join(
        f"| {k} | {json.dumps(v) if isinstance(v, dict) else v} |" for k, v in report.items()
    )
    (a.out_dir / "validation.md").write_text(
        f"# Washington PBF validation\n\n| Field | Value |\n|---|---|\n{rows}\n"
    )
    print(json.dumps(report, indent=2))
    return 0 if report["status"] == "PASS" else 1


if __name__ == "__main__":
    sys.exit(main())
