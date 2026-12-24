"""Read-only reader for trail network schema version 1, as written by network.py.

node_ids: little-endian int64. coords: little-endian int32 (lat_e7, lon_e7) pairs.
Names and other OSM tags are read from way.tags. Anything that does not match that
layout stops the run.
"""
import json
import sqlite3
import struct
from pathlib import Path

EXPECTED = {
    "meta": set(),
    "way": {"way_id", "include_rule", "tags"},
    "node": {"node_id", "lat_e7", "lon_e7", "degree", "tags"},
    "segment": {"segment_id", "way_id", "seq", "from_node", "to_node", "node_ids", "coords",
                "access_status", "access_tag", "has_conditional", "lifecycle"},
    "issue": {"kind", "way_id", "node_id", "detail"},
    "connector_candidate": {"way_id", "highway", "reason", "shared_node_count"},
}
NODE_CHECK_EVERY = 500


class SchemaError(Exception):
    pass


def connect(path):
    uri = Path(path).resolve().as_uri() + "?mode=ro&immutable=1"
    con = sqlite3.connect(uri, uri=True)
    con.execute("PRAGMA query_only = ON")
    return con


def q(name):
    return '"' + name.replace('"', '""') + '"'


def columns(con, table):
    return [r[1] for r in con.execute(f"PRAGMA table_info({q(table)})")]


def inspect(con):
    out = {}
    for kind, name, sql in con.execute("SELECT type, name, sql FROM sqlite_master ORDER BY type, name").fetchall():
        entry = {"type": kind, "sql": sql}
        if kind == "table":
            entry["columns"] = columns(con, name)
            entry["rows"] = con.execute(f"SELECT COUNT(*) FROM {q(name)}").fetchone()[0]
            entry["sample"] = [[v.hex()[:96] if isinstance(v, bytes) else (v[:160] if isinstance(v, str) else v)
                                for v in r] for r in con.execute(f"SELECT * FROM {q(name)} LIMIT 2")]
        out[name] = entry
    return out


def check_schema(con):
    problems = []
    for table, needed in EXPECTED.items():
        have = set(columns(con, table))
        if not have:
            problems.append(f"table {table} missing")
        elif needed - have:
            problems.append(f"{table} lacks {sorted(needed - have)}")
    if problems:
        raise SchemaError("; ".join(problems))


def node_ids(blob):
    if len(blob) % 8:
        raise SchemaError("node_ids length is not a multiple of 8")
    return struct.unpack(f"<{len(blob) // 8}q", blob)


def coords(blob):
    if len(blob) % 8 or len(blob) < 16:
        raise SchemaError("coords is not two or more int32 pairs")
    pts = [(lat / 1e7, lon / 1e7) for lat, lon in struct.iter_unpack("<ii", blob)]
    if not all(44.5 <= lat <= 50.0 and -126.5 <= lon <= -115.5 for lat, lon in pts):
        raise SchemaError("decoded coordinates fall outside Washington")
    return pts


def _check_node(con, node, point):
    row = con.execute("SELECT lat_e7, lon_e7 FROM node WHERE node_id = ?", (node,)).fetchone()
    if row is None or (round(point[0] * 1e7), round(point[1] * 1e7)) != row:
        raise SchemaError(f"segment end does not match node table at node {node}")


def segments(con):
    """Yield one dict per segment, streaming."""
    sql = """SELECT s.segment_id, s.way_id, s.from_node, s.to_node, s.node_ids, s.coords,
                    s.access_status, s.access_tag, s.has_conditional, s.lifecycle,
                    w.way_id, w.include_rule, w.tags
             FROM segment s LEFT JOIN way w ON w.way_id = s.way_id"""
    last_way, tags = object(), {}
    for n, row in enumerate(con.execute(sql)):
        sid, way, a, b, ids_blob, geom, access, access_tag, conditional, lifecycle, joined, rule, raw = row
        if joined is None:
            raise SchemaError(f"segment {sid} has no way row")
        ids, pts = node_ids(ids_blob), coords(geom)
        if len(ids) != len(pts) or ids[0] != a or ids[-1] != b:
            raise SchemaError(f"segment {sid}: node_ids disagree with coords or endpoints")
        if n % NODE_CHECK_EVERY == 0:
            _check_node(con, a, pts[0])
            _check_node(con, b, pts[-1])
        if way != last_way:
            last_way, tags = way, json.loads(raw or "{}")
        yield {"id": sid, "way": way, "a": a, "b": b, "pts": pts, "node_ids": ids_blob,
               "name": tags.get("name"), "ref": tags.get("ref"), "highway": tags.get("highway"),
               "surface": tags.get("surface"), "bridge": tags.get("bridge"),
               "include_rule": rule, "access": access, "access_tag": access_tag,
               "has_conditional": conditional, "lifecycle": lifecycle}


def tagged_nodes(con, wanted):
    """Barrier/access/ford nodes (the only nodes stored with tags) among `wanted`."""
    out = {}
    for node, lat, lon, raw in con.execute(
            "SELECT node_id, lat_e7, lon_e7, tags FROM node WHERE tags IS NOT NULL AND tags NOT IN ('', '{}')"):
        if node in wanted:
            out[node] = {"node": node, "at": [lat / 1e7, lon / 1e7], "tags": json.loads(raw)}
    return out


def connector_summary(con):
    """Statewide counts only: the table has no node ids or geometry, so rows cannot be placed."""
    rows = con.execute("SELECT highway, reason, COUNT(*), SUM(shared_node_count) FROM connector_candidate "
                       "GROUP BY highway, reason ORDER BY COUNT(*) DESC").fetchall()
    return {"total": sum(r[2] for r in rows), "locatable_by_area": False,
            "by_highway": [{"highway": h, "reason": why, "ways": n, "shared_nodes": k} for h, why, n, k in rows]}


def issues(con, ways, nodes, limit=100):
    """Match on way or node: junction_across_layers rows have no way id."""
    counts, rows = {}, []
    for kind, way, node, detail in con.execute("SELECT kind, way_id, node_id, detail FROM issue"):
        if way in ways or (way is None and node in nodes):
            counts[kind] = counts.get(kind, 0) + 1
            if len(rows) < limit:
                rows.append({"kind": kind, "way_id": way, "node_id": node, "detail": detail})
    return {"by_kind": counts, "rows": rows}


def way_search(con, pattern):
    """Search every retained way's tags, including tags other than name/ref."""
    return [{"way_id": w, "include_rule": r, "tags": json.loads(t)} for w, r, t in
            con.execute("SELECT way_id, include_rule, tags FROM way WHERE tags LIKE ? LIMIT 50", (pattern,))]
