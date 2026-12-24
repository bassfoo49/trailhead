"""SYNTHETIC tests. Databases are built by the real network.build from invented OSM data;
passing says nothing about real Washington trails."""
import json
import sqlite3
import struct
import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
sys.path[:0] = [str(ROOT / "geographic"), str(ROOT)]
import network  # noqa: E402
import dbadapter  # noqa: E402
import graph  # noqa: E402
import validate_geography as vg  # noqa: E402


def seg(a, b, pa, pb, name=None, access="unknown", way=None):
    return {"id": f"{a}{b}", "way": way or f"{a}{b}", "a": a, "b": b, "pts": [pa, pb], "name": name,
            "access": access, "m": graph.metres(pa, pb)}


A, B, C, D, E = (46.0, -122.0), (46.001, -122.0), (46.002, -122.0), (46.001, -121.999), (46.003, -122.0)


def diamond():
    return [seg("a", "b", A, B), seg("b", "c", B, C), seg("a", "d", A, D), seg("d", "c", D, C)]


def path(segs, start, end):
    hit = graph.shortest(segs, graph.adjacency(segs), {start}, {end})
    return hit and [segs[i]["id"] for i in hit[0]]


def test_chain():
    assert path([seg("a", "b", A, B), seg("b", "c", B, C)], "a", "c") == ["ab", "bc"]


def test_branching():
    segs = [seg("a", "b", A, B), seg("b", "c", B, C), seg("b", "d", B, D)]
    assert len(graph.adjacency(segs)["b"]) == 3


def test_alternatives_and_disjoint_paths():
    segs, adj = diamond(), graph.adjacency(diamond())
    assert len(graph.alternatives(segs, adj, {"a"}, {"c"})) == 2
    assert graph.disjoint_paths(adj, {"a"}, {"c"}) == 2


def test_disconnected():
    segs = [seg("a", "b", A, B), seg("c", "e", C, E)]
    assert path(segs, "a", "e") is None
    assert len(graph.components(segs)) == 2


def test_loop_cycle_rank():
    segs = diamond()
    assert len(segs) - len(vg.node_positions(segs)) + len(graph.components(segs)) == 1


def test_restricted_changes_connectivity():
    segs = [seg("a", "b", A, B, "T"), seg("b", "c", B, C, "T", "restricted")]
    spec = {"waypoints": [[{"point": list(A)}], [{"point": list(C)}]]}
    res = vg.run_route(spec, {}, segs, vg.node_positions(segs))
    assert res["geometric"]["connected"] and res["without_prohibited"]["connected"]
    assert not res["without_prohibited_or_restricted"]["connected"]
    assert len(res["geometric"]["single_points_of_failure"]) == 2


def test_same_name_far_apart_stays_separate():
    segs = [seg("a", "b", A, B, "Lake Trail"), seg("x", "y", (48.0, -121.0), (48.001, -121.0), "Lake Trail")]
    uf = graph.UnionFind()
    for s in segs:
        uf.union(s["a"], s["b"])
    assert vg.statewide({"lake": segs}, uf)["lake"]["network_components"] == 2


def test_gap_detected():
    near = (46.00101, -122.0)
    segs = [seg("a", "b", A, B), seg("c", "e", near, E)]
    degree = {"a": 1, "b": 1, "c": 1, "e": 1}
    gaps = vg.find_gaps(segs, degree, {"a": 0, "b": 0, "c": 1, "e": 1}, vg.node_positions(segs))
    assert gaps and gaps[0]["gap_m"] < 2


BIG = 2**62  # node ids beyond 32 bits


def e7(p):
    return round(p[0] * 1e7), round(p[1] * 1e7)


class Source:
    """Two named paths, an unnoded crossing path, a gate, and an excluded road."""
    nodes = {BIG: (45.590, -122.392), BIG + 9: (45.595, -122.396), BIG + 1: (45.600, -122.400),
             BIG + 2: (45.6065, -122.406), BIG + 3: (45.592, -122.398), BIG + 4: (45.592, -122.390)}
    ways = [
        (100, {"highway": "path", "name": "Lacamas Creek Trail"}, [BIG, BIG + 9, BIG + 1]),
        (101, {"highway": "path", "name": "Round Lake Loop", "ref": "CG1500A"}, [BIG + 1, BIG + 2]),
        (102, {"highway": "footway", "bridge": "yes", "layer": "1"}, [BIG + 3, BIG + 4]),
        (103, {"highway": "residential"}, [BIG, BIG + 2]),
    ]

    def highway_way_refs(self):
        yield from self.ways

    def highway_ways(self):
        for way, tags, refs in self.ways:
            yield way, tags, refs, [e7(self.nodes[n]) for n in refs]

    def tagged_nodes(self):
        yield BIG + 9, {"barrier": "gate"}, e7(self.nodes[BIG + 9])


def make_db(path):
    network.build(Source(), path, {"source_url": "synthetic"})


def run(db, out, *extra):
    return vg.main([str(db), "--out-dir", str(out), *extra])


def test_end_to_end_real_writer_read_only(tmp_path):
    db = tmp_path / "n.sqlite"
    make_db(db)
    before = vg.sha256(db)
    assert run(db, tmp_path / "r", "--expected-sha256", before) == 0
    rep = json.loads((tmp_path / "r" / "geographic_validation.json").read_text())
    area = rep["areas"]["lacamas"]
    route = area["routes"]["south_to_round_lake"]["geometric"]
    assert route["connected"] and route["barrier_and_access_nodes"][0]["tags"] == {"barrier": "gate"}
    assert rep["connector_candidates"]["total"] == 1
    assert area["components_within_box"] == 2  # the crossing path shares no node
    assert area["unnoded_crossings_on_named_groups"]["count"] == 1
    assert rep["way_tag_search"]["CG1500A"][0]["way_id"] == 101
    assert vg.sha256(db) == before
    with pytest.raises(sqlite3.OperationalError):
        dbadapter.connect(db).execute("DELETE FROM way")


def test_packed_layouts():
    assert dbadapter.node_ids(struct.pack("<2q", -5, 2**63 - 1)) == (-5, 2**63 - 1)
    assert dbadapter.coords(struct.pack("<iiii", 460000000, -1220000000, 460010000, -1220000000)) == [
        (46.0, -122.0), (46.001, -122.0)]
    with pytest.raises(dbadapter.SchemaError):  # swapped order must not be accepted
        dbadapter.coords(struct.pack("<iiii", -1220000000, 460000000, -1220000000, 460010000))


def test_bad_hash_stops_before_opening(tmp_path, monkeypatch):
    db = tmp_path / "n.sqlite"
    make_db(db)
    monkeypatch.setattr(dbadapter, "connect", lambda p: pytest.fail("database was opened"))
    assert run(db, tmp_path / "a", "--expected-sha256", "0" * 64) == 1


@pytest.mark.parametrize("damage", [
    "DROP TABLE issue",
    "UPDATE segment SET from_node = 1",
    "UPDATE node SET lat_e7 = lat_e7 + 5",
])
def test_mismatched_database_exits_2(tmp_path, damage):
    db = tmp_path / "n.sqlite"
    make_db(db)
    con = sqlite3.connect(db)
    con.execute(damage)
    con.commit()
    con.close()
    assert run(db, tmp_path / "r") == 2


def test_crossing_lines_do_not_connect():
    segs = [seg("a", "b", (46.0, -122.0), (46.002, -121.998)),
            seg("c", "e", (46.002, -122.0), (46.0, -121.998))]
    assert len(graph.components(segs)) == 2
    assert path(segs, "a", "e") is None
    assert len(vg.unnoded_crossings(segs, [0, 1])) == 1


def test_signed_64_bit_node_ids(tmp_path):
    big = 2**63 - 1
    segs = [seg(big - 1, big, A, B), seg(big, -big, B, C)]
    assert len(graph.components(segs)) == 1


def test_reads_what_the_writer_packs(tmp_path):
    db = tmp_path / "n.sqlite"
    make_db(db)
    first = next(dbadapter.segments(dbadapter.connect(db)))
    assert dbadapter.node_ids(first["node_ids"]) == (BIG, BIG + 9, BIG + 1)
    assert [e7(p) for p in first["pts"]] == [e7(Source.nodes[n]) for n in (BIG, BIG + 9, BIG + 1)]


def test_issue_without_way_id_is_matched_by_node(tmp_path):
    db = tmp_path / "n.sqlite"
    make_db(db)
    con = sqlite3.connect(db)
    con.execute("INSERT INTO issue VALUES ('junction_across_layers', NULL, ?, '0,1')", (BIG + 1,))
    con.commit()
    con.close()
    found = dbadapter.issues(dbadapter.connect(db), set(), {BIG + 1})
    assert found["by_kind"] == {"junction_across_layers": 1}
