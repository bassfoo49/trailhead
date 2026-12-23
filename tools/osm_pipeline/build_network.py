#!/usr/bin/env python3
"""Build the trail network from a PBF that validate_pbf.py has passed."""
import argparse
import hashlib
import json
import resource
import sys
import time
from importlib.metadata import version
from pathlib import Path

import network
import validate_network


def digest(path, name):
    # Same as validate_pbf.digest, which cannot be imported without osmium.
    h = hashlib.new(name)
    with path.open("rb") as f:
        while chunk := f.read(1024 * 1024):
            h.update(chunk)
    return h.hexdigest()


def run(pbf, source_report, out, report_dir, source_factory=None, library=None):
    started = time.monotonic()
    report = {"status": "FAIL", "geographic_acceptance": "NOT PERFORMED (Milestone 2B)"}
    partial = out.with_name(out.name + ".partial")
    out.parent.mkdir(parents=True, exist_ok=True)
    out.unlink(missing_ok=True)
    partial.unlink(missing_ok=True)
    try:
        source = json.loads(source_report.read_text())
        if source.get("status") != "PASS":
            raise RuntimeError("source validation did not pass")
        if digest(pbf, "sha256") != source["sha256"]:
            raise RuntimeError("PBF does not match the validated SHA-256")
        meta = {
            "source_url": source["source_url"],
            "source_sha256": source["sha256"],
            "replication_timestamp": source.get("replication_timestamp") or "",
            "library": library or f"pyosmium {version('osmium')}",
            "attribution": source["attribution"],
        }
        report["source"] = meta
        if source_factory is None:
            from osm_source import PbfSource as source_factory
        t = time.monotonic()
        report["extraction"] = network.build(source_factory(pbf), partial, meta)
        report["extract_seconds"] = round(time.monotonic() - t, 1)
        t = time.monotonic()
        errors, report["network"] = validate_network.check(partial)
        report["validate_seconds"] = round(time.monotonic() - t, 1)
        report["errors"] = errors
        if errors:
            raise RuntimeError(f"structural checks failed: {', '.join(sorted(errors))}")
        report["database_bytes"] = partial.stat().st_size
        report["database_sha256"] = digest(partial, "sha256")
        partial.rename(out)
        report["status"] = "PASS"
    except Exception as e:  # any failure must still produce a report
        report["error"] = f"{type(e).__name__}: {e}"
        partial.unlink(missing_ok=True)

    report["total_seconds"] = round(time.monotonic() - started, 1)
    # ru_maxrss is in KiB on Linux.
    report["peak_memory_mib"] = resource.getrusage(resource.RUSAGE_SELF).ru_maxrss // 1024
    report_dir.mkdir(parents=True, exist_ok=True)
    (report_dir / "network.json").write_text(json.dumps(report, indent=2) + "\n")
    rows = "\n".join(
        f"| {k} | {json.dumps(v) if isinstance(v, dict) else v} |" for k, v in report.items())
    (report_dir / "network.md").write_text(
        f"# Washington trail network build\n\n| Field | Value |\n|---|---|\n{rows}\n")
    return report


def main():
    p = argparse.ArgumentParser()
    p.add_argument("pbf", type=Path)
    p.add_argument("--source-report", type=Path, default=Path("report/validation.json"))
    p.add_argument("--out", type=Path, default=Path("out/wa-trail-network.sqlite"))
    p.add_argument("--report-dir", type=Path, default=Path("report"))
    a = p.parse_args()
    report = run(a.pbf, a.source_report, a.out, a.report_dir)
    print(json.dumps(report, indent=2))
    return 0 if report["status"] == "PASS" else 1


if __name__ == "__main__":
    sys.exit(main())
