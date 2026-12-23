#!/usr/bin/env python3
"""Structural checks and statistics, read back from the finished database.

Passing means the file is internally consistent. It does not show that the
topology matches the ground.
"""
import argparse
import hashlib
import json
import sqlite3
import sys
from collections import Counter

from network import Components, pack_ids, unpack_coords, unpack_ids

MAX_EXAMPLES = 5


def check(db_path):
    """Return (errors, stats). `errors` maps a check name to count and examples."""
    db = sqlite3.connect(db_path)
    errors = {}

    def fail(name, example):
        e = errors.setdefault(name, {"count": 0, "examples": []})
        e["count"] += 1
        if len(e["examples"]) < MAX_EXAMPLES:
            e["examples"].append(str(example))

    for (result,) in db.execute("PRAGMA integrity_check"):
        if result != "ok":
            fail("sqlite_integrity", result)
    for (sid,) in db.execute("SELECT segment_id FROM segment GROUP BY segment_id HAVING COUNT(*)>1"):
        fail("duplicate_segment_id", sid)
    for (sid,) in db.execute("SELECT segment_id FROM segment s WHERE NOT EXISTS"
                             " (SELECT 1 FROM way w WHERE w.way_id=s.way_id)"):
        fail("missing_source_way", sid)

    nodes = {n: ((lat, lon), deg) for n, lat, lon, deg in
             db.execute("SELECT node_id,lat_e7,lon_e7,degree FROM node")}
    degree, interior = Counter(), set()
    components, open_components = Components(), Components()
    total_m, by_access = 0.0, Counter()
    component_m = []  # (from_node, length)
    rebuilt = {}  # way_id -> node ids joined in seq order

    query = ("SELECT segment_id,way_id,from_node,to_node,length_m,node_ids,coords,access_status"
             " FROM segment ORDER BY way_id,seq")
    for sid, way_id, a, b, metres, id_blob, coord_blob, status in db.execute(query):
        if len(id_blob) % 8 or len(coord_blob) != len(id_blob) or len(id_blob) < 16:
            fail("invalid_geometry", sid)
            continue
        ids, pts = unpack_ids(id_blob), unpack_coords(coord_blob)
        if any(abs(lat) > 900_000_000 or abs(lon) > 1_800_000_000 for lat, lon in pts):
            fail("invalid_geometry", sid)
        if metres <= 0 or len(set(pts)) < 2:
            fail("zero_length_segment", sid)
        if (ids[0], ids[-1]) != (a, b):
            fail("endpoint_mismatch", sid)
        for node, pt in ((a, pts[0]), (b, pts[-1])):
            if node not in nodes:
                fail("missing_endpoint_node", f"{sid} node {node}")
            elif nodes[node][0] != pt:
                fail("junction_coordinate_mismatch", f"{sid} node {node}")
            degree[node] += 1
        for node in ids[1:-1]:
            if node in interior:
                fail("unsplit_junction", f"{sid} node {node}")
            interior.add(node)
        components.union(a, b)
        total_m += metres
        by_access[status] += 1
        component_m.append((a, metres))
        if status not in ("prohibited", "restricted"):
            open_components.union(a, b)
        chain = rebuilt.setdefault(way_id, [])
        chain.extend(ids[1:] if chain and chain[-1] == ids[0] else ids)

    for node in interior.intersection(degree):
        fail("unsplit_junction", f"node {node} is both interior and endpoint")
    for node, (_, deg) in nodes.items():
        if degree[node] != deg:
            fail("junction_degree_mismatch", f"node {node}: stored {deg}, found {degree[node]}")
    for way_id, digest in db.execute("SELECT way_id,refs_sha256 FROM way WHERE complete=1"):
        if hashlib.sha256(pack_ids(rebuilt.get(way_id, []))).digest() != digest:
            fail("way_reconstruction", way_id)
    if not component_m:
        fail("empty_network", "no segments")

    sizes, lengths = Counter(), Counter()
    for node, metres in component_m:
        root = components.find(node)
        sizes[root] += 1
        lengths[root] += metres
    stats = {
        "segments": len(component_m),
        "source_ways": db.execute("SELECT COUNT(*) FROM way").fetchone()[0],
        "incomplete_ways": db.execute("SELECT COUNT(*) FROM way WHERE complete=0").fetchone()[0],
        "endpoint_nodes": len(degree),
        "junctions_degree_3_plus": sum(d >= 3 for d in degree.values()),
        "dead_ends": sum(d == 1 for d in degree.values()),
        "total_length_km": round(total_m / 1000, 3),
        "segments_by_access": dict(sorted(by_access.items())),
        "components": len(sizes),
        "largest_component_segments": max(sizes.values(), default=0),
        "largest_component_km": round(max(lengths.values(), default=0) / 1000, 3),
        "single_segment_components": sum(n == 1 for n in sizes.values()),
        "components_without_restricted_or_prohibited":
            len({open_components.find(n) for n in list(open_components.parent)}),
        "issues_by_kind": dict(db.execute(
            "SELECT kind,COUNT(*) FROM issue GROUP BY kind ORDER BY kind")),
        "connector_candidates": db.execute(
            "SELECT COUNT(*) FROM connector_candidate").fetchone()[0],
    }
    db.close()
    return errors, stats


def main():
    p = argparse.ArgumentParser()
    p.add_argument("database")
    errors, stats = check(p.parse_args().database)
    print(json.dumps({"errors": errors, "stats": stats}, indent=2))
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
