"""Topology and SQLite export. No osmium import, so it is testable without it.

A "source" provides:
  highway_way_refs()  -> (way_id, tags, [node_id])                     ways with `highway`
  highway_ways()      -> (way_id, tags, [node_id], [(lat_e7, lon_e7) | None])
  tagged_nodes()      -> (node_id, tags, (lat_e7, lon_e7))            barrier/access nodes
Ways must arrive in ascending id order, which makes the output deterministic.
"""
import hashlib
import json
import math
import sqlite3
import struct
from collections import Counter

import rules

SCHEMA_VERSION = "1"
EARTH_RADIUS_M = 6371008.8

SCHEMA = """
CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT) WITHOUT ROWID;
CREATE TABLE way(
  way_id INTEGER PRIMARY KEY, include_rule TEXT NOT NULL, tags TEXT NOT NULL,
  refs_sha256 BLOB NOT NULL, complete INTEGER NOT NULL);
CREATE TABLE node(
  node_id INTEGER PRIMARY KEY, lat_e7 INTEGER NOT NULL, lon_e7 INTEGER NOT NULL,
  degree INTEGER NOT NULL, tags TEXT);
CREATE TABLE segment(
  segment_id TEXT PRIMARY KEY, way_id INTEGER NOT NULL REFERENCES way(way_id),
  seq INTEGER NOT NULL, from_node INTEGER NOT NULL, to_node INTEGER NOT NULL,
  from_index INTEGER NOT NULL, to_index INTEGER NOT NULL, length_m REAL NOT NULL,
  is_loop INTEGER NOT NULL, node_ids BLOB NOT NULL, coords BLOB NOT NULL,
  highway TEXT NOT NULL, name TEXT, ref TEXT, surface TEXT, tracktype TEXT,
  bridge TEXT, tunnel TEXT, layer TEXT, access_status TEXT NOT NULL, access_tag TEXT,
  foot_oneway TEXT, has_conditional INTEGER NOT NULL, lifecycle TEXT,
  component_id INTEGER);
CREATE TABLE issue(kind TEXT NOT NULL, way_id INTEGER, node_id INTEGER, detail TEXT);
CREATE TABLE connector_candidate(
  way_id INTEGER PRIMARY KEY, highway TEXT NOT NULL, reason TEXT NOT NULL,
  shared_node_count INTEGER NOT NULL);
"""

INDEXES = """
CREATE INDEX segment_way ON segment(way_id, seq);
CREATE INDEX segment_from ON segment(from_node);
CREATE INDEX segment_to ON segment(to_node);
CREATE INDEX segment_component ON segment(component_id);
"""


def pack_ids(ids):
    return struct.pack(f"<{len(ids)}q", *ids)


def unpack_ids(blob):
    return list(struct.unpack(f"<{len(blob) // 8}q", blob))


def pack_coords(coords):
    return struct.pack(f"<{2 * len(coords)}i", *[v for c in coords for v in c])


def unpack_coords(blob):
    values = struct.unpack(f"<{len(blob) // 4}i", blob)
    return list(zip(values[::2], values[1::2]))


def length_m(coords):
    total = 0.0
    for (lat1, lon1), (lat2, lon2) in zip(coords, coords[1:]):
        p1, p2 = math.radians(lat1 / 1e7), math.radians(lat2 / 1e7)
        dlon = math.radians((lon2 - lon1) / 1e7)
        h = math.sin((p2 - p1) / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dlon / 2) ** 2
        total += 2 * EARTH_RADIUS_M * math.asin(math.sqrt(h))
    return total


def dedupe(refs):
    """Indexes of refs left after collapsing consecutive repeats."""
    return [i for i, r in enumerate(refs) if i == 0 or r != refs[i - 1]]


def find_shared(source):
    """Pass 1: nodes used by retained ways, and those used more than once."""
    used, shared = set(), set()
    for _, tags, refs in source.highway_way_refs():
        if not rules.include(tags)[0]:
            continue
        for i in dedupe(refs):
            node = refs[i]
            if node in used:
                shared.add(node)
            else:
                used.add(node)
    return used, shared


def split_way(refs, coords, shared):
    """Cut one way into pieces. Returns (pieces, issues).

    A piece is a list of indexes into `refs`. Missing locations end a piece and are
    never bridged. Pieces with no extent are reported, not emitted.
    """
    issues = []
    kept = dedupe(refs)
    if len(kept) < len(refs):
        issues.append(("duplicate_consecutive_node", None, None))
    if max(Counter(refs[i] for i in kept).values(), default=0) > 1:
        closed_only = (refs[0] == refs[-1] and len(kept) >= 4
                       and len({refs[i] for i in kept}) == len(kept) - 1)
        if not closed_only:
            issues.append(("self_touching_way", None, None))

    runs, run = [], []
    for i in kept:
        if coords[i] is None:
            issues.append(("missing_node_location", refs[i], None))
            runs.append(run)
            run = []
        else:
            run.append(i)
    runs.append(run)

    pieces = []
    for run in runs:
        start = 0
        for k in range(1, len(run)):
            if k == len(run) - 1 or refs[run[k]] in shared:
                piece = run[start:k + 1]
                if len({coords[i] for i in piece}) < 2:
                    issues.append(("zero_length_piece", refs[piece[0]],
                                   f"to node {refs[piece[-1]]}"))
                else:
                    pieces.append(piece)
                start = k
    if not pieces:
        issues.append(("way_without_segments", None, None))
    return pieces, issues


class Components:
    def __init__(self):
        self.parent = {}

    def find(self, x):
        parent = self.parent
        parent.setdefault(x, x)
        while parent[x] != x:
            parent[x] = parent[parent[x]]
            x = parent[x]
        return x

    def union(self, a, b):
        a, b = self.find(a), self.find(b)
        if a != b:
            # The smallest node id is the component id, independent of input order.
            self.parent[max(a, b)] = min(a, b)


def _json(tags):
    return json.dumps(tags, sort_keys=True, ensure_ascii=False, separators=(",", ":"))


def build(source, db_path, meta):
    """Write the network database. Returns extraction statistics."""
    used, shared = find_shared(source)
    db = sqlite3.connect(db_path)
    db.executescript(SCHEMA)
    db.executemany("INSERT INTO meta VALUES(?,?)", sorted(
        {**meta, "schema_version": SCHEMA_VERSION,
         "rules_version": rules.RULES_VERSION}.items()))

    retained, excluded = Counter(), Counter()
    degree, node_coords = Counter(), {}
    components = Components()
    edges, shapes, layers = {}, {}, {}
    last_way = None

    def issue(kind, way_id=None, node_id=None, detail=None):
        db.execute("INSERT INTO issue VALUES(?,?,?,?)", (kind, way_id, node_id, detail))

    for way_id, tags, refs, coords in source.highway_ways():
        if last_way is not None and way_id <= last_way:
            raise RuntimeError(f"ways not in ascending id order at way {way_id}")
        last_way = way_id
        keep, reason = rules.include(tags)
        if not keep:
            excluded[reason] += 1
            touching = len(set(refs) & used)
            if touching >= 2:
                db.execute("INSERT INTO connector_candidate VALUES(?,?,?,?)",
                           (way_id, tags.get("highway", ""), reason, touching))
            continue

        retained[reason] += 1
        pieces, problems = split_way(refs, coords, shared)
        for kind, node_id, detail in problems:
            issue(kind, way_id, node_id, detail)
        if rules.ambiguous_oneway(tags):
            issue("ambiguous_foot_oneway", way_id)
        if tags.get("area") == "yes":
            issue("area_perimeter_only", way_id)

        kept = dedupe(refs)
        lost = {"missing_node_location", "zero_length_piece", "way_without_segments"}
        db.execute("INSERT INTO way VALUES(?,?,?,?,?)", (
            way_id, reason, _json(tags),
            hashlib.sha256(pack_ids([refs[i] for i in kept])).digest(),
            int(not any(p[0] in lost for p in problems))))

        layer = tags.get("layer", "0")
        for i in kept[1:-1]:
            if refs[i] in shared:
                layers.setdefault(refs[i], set()).add(layer)

        status, access_tag = rules.access(tags)
        for seq, piece in enumerate(pieces):
            ids = [refs[i] for i in piece]
            pts = [coords[i] for i in piece]
            segment_id = f"{way_id}:{seq}"
            a, b = ids[0], ids[-1]
            db.execute(f"INSERT INTO segment VALUES({','.join('?' * 25)})", (
                segment_id, way_id, seq, a, b, piece[0], piece[-1],
                round(length_m(pts), 2), int(a == b), pack_ids(ids), pack_coords(pts),
                tags["highway"], tags.get("name"), tags.get("ref"), tags.get("surface"),
                tags.get("tracktype"), tags.get("bridge"), tags.get("tunnel"),
                tags.get("layer"), status, access_tag, rules.foot_oneway(tags),
                int(rules.has_conditional(tags)), rules.lifecycle_flags(tags), None))
            degree[a] += 1
            degree[b] += 1
            node_coords[a], node_coords[b] = pts[0], pts[-1]
            components.union(a, b)
            # A repeated edge has both ends shared, so it is always a 2-node segment.
            if len(ids) == 2:
                edge = (min(a, b), max(a, b))
                if edge in edges:
                    issue("shared_edge", way_id, a, f"also in segment {edges[edge]}")
                else:
                    edges[edge] = segment_id
            forward = pack_coords(pts)
            shape = hashlib.sha256(min(forward, pack_coords(pts[::-1]))).digest()[:16]
            if shape in shapes:
                issue("duplicate_geometry", way_id, a, f"same as segment {shapes[shape]}")
            else:
                shapes[shape] = segment_id

    for node_id, values in sorted(layers.items()):
        if len(values) > 1:
            issue("junction_across_layers", None, node_id, ",".join(sorted(values)))

    tagged = {}
    for node_id, tags, coord in source.tagged_nodes():
        if node_id in used and coord is not None:
            tagged[node_id] = _json(tags)
            node_coords[node_id] = coord
    db.executemany("INSERT INTO node VALUES(?,?,?,?,?)", (
        (n, *node_coords[n], degree[n], tagged.get(n)) for n in sorted(node_coords)))

    db.executescript(INDEXES)
    db.executemany("UPDATE segment SET component_id=? WHERE from_node=?",
                   ((components.find(n), n) for n in sorted(degree)))
    db.commit()
    db.close()
    return {"retained_ways": dict(sorted(retained.items())),
            "excluded_highway_ways": dict(sorted(excluded.items())),
            "retained_way_total": sum(retained.values()),
            "excluded_highway_way_total": sum(excluded.values())}
