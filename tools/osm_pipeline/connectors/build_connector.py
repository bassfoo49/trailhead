"""Write the supplemental connector layer. The main database is only read.

    python build_connector.py --pbf washington-261222.osm.pbf --db wa-trail-network.sqlite --out out
"""
import argparse
import hashlib
import json
import sqlite3
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
import network  # noqa: E402
import rules    # noqa: E402

SCHEMA = """
CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT);
CREATE TABLE way(way_id INTEGER PRIMARY KEY, excluded_reason TEXT, tags TEXT,
  node_ids BLOB, coords BLOB);
CREATE TABLE segment(segment_id TEXT PRIMARY KEY, way_id INTEGER, seq INTEGER,
  from_node INTEGER, to_node INTEGER, length_m REAL, node_ids BLOB, coords BLOB,
  highway TEXT, access_status TEXT, access_tag TEXT);
"""


def sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def open_readonly(path):
    return sqlite3.connect(Path(path).resolve().as_uri() + "?mode=ro", uri=True)


def find_junctions(main, nodes):
    """Scan every main segment, so no junction in any component is missed.

    Returns {node_id: component_id}. Fails if a connector node is in the middle of a
    main segment, because this experiment never splits main segments.
    """
    found = {}
    query = "SELECT segment_id, from_node, to_node, node_ids, component_id FROM segment"
    for segment_id, a, b, blob, component in main.execute(query):
        for node in nodes.intersection(network.unpack_ids(blob)):
            if node not in (a, b):
                raise ValueError(f"node {node} is inside main segment {segment_id}")
            found[node] = component
    return found


def build(ways, main_path, out_path, meta):
    """`ways` is [(way_id, tags, refs, coords)] for the connector ways."""
    main = open_readonly(main_path)
    nodes = {n for way in ways for n in way[2]}
    junctions = set(find_junctions(main, nodes))
    main.close()
    refs_used = [n for way in ways for n in set(way[2])]
    junctions |= {n for n in refs_used if refs_used.count(n) > 1}

    Path(out_path).unlink(missing_ok=True)
    out = sqlite3.connect(out_path)
    out.executescript(SCHEMA)
    out.executemany("INSERT INTO meta VALUES(?,?)",
                    sorted({**meta, "rules_version": rules.RULES_VERSION}.items()))
    for way_id, tags, refs, coords in ways:
        keep, reason = rules.include(tags)
        if keep:
            raise ValueError(f"way {way_id} is already retained by the rules")
        if any(c is None for c in coords):
            raise ValueError(f"way {way_id} has a missing node location")
        out.execute("INSERT INTO way VALUES(?,?,?,?,?)", (
            way_id, reason, json.dumps(tags, sort_keys=True),
            network.pack_ids(refs), network.pack_coords(coords)))
        pieces, problems = network.split_way(refs, coords, junctions)
        if problems:
            raise ValueError(f"way {way_id}: {problems}")
        status, access_tag = rules.access(tags)
        for seq, piece in enumerate(pieces):
            ids = [refs[i] for i in piece]
            points = [coords[i] for i in piece]
            out.execute("INSERT INTO segment VALUES(?,?,?,?,?,?,?,?,?,?,?)", (
                f"{way_id}:{seq}", way_id, seq, ids[0], ids[-1],
                network.length_m(points), network.pack_ids(ids),
                network.pack_coords(points), tags["highway"], status, access_tag))
    out.commit()
    out.close()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--pbf", required=True)
    parser.add_argument("--db", required=True)
    parser.add_argument("--out", default="out")
    args = parser.parse_args()
    config = json.loads((HERE / "stevens_pass.json").read_text())

    if sha256(args.pbf) != config["pbf_sha256"]:
        sys.exit("PBF checksum does not match the 2026-12-22 snapshot")
    from osm_source import PbfSource
    wanted = set(config["connector_ways"])
    ways = [w for w in PbfSource(args.pbf).highway_ways() if w[0] in wanted]
    if {w[0] for w in ways} != wanted:
        sys.exit("connector way missing from the PBF")

    Path(args.out).mkdir(parents=True, exist_ok=True)
    out_path = Path(args.out) / "connector.sqlite"
    build(ways, args.db, out_path, {
        "pbf_sha256": config["pbf_sha256"], "database_sha256": sha256(args.db),
        "attribution": "(c) OpenStreetMap contributors, ODbL 1.0"})
    print(f"wrote {out_path}")


if __name__ == "__main__":
    main()
