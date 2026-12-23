import hashlib
import json
import sqlite3

import pytest

import build_network
import network
import rules
import validate_network


def pt(n):
    """Distinct synthetic coordinates for node n."""
    return (470_000_000 + n * 1000, -1_220_000_000 + (n % 7) * 1000)


class Source:
    def __init__(self, ways, coords=None, nodes=()):
        self.ways = ways  # [(way_id, tags, refs)]
        self.coords = coords or {}
        self.nodes = nodes

    def highway_way_refs(self):
        yield from self.ways

    def highway_ways(self):
        for way_id, tags, refs in self.ways:
            yield way_id, tags, refs, [self.coords.get(r, pt(r)) for r in refs]

    def tagged_nodes(self):
        yield from self.nodes


PATH = {"highway": "path"}


def build(tmp_path, ways, name="n.sqlite", **kw):
    db_path = tmp_path / name
    stats = network.build(Source(ways, **kw), db_path, {})
    errors, checked = validate_network.check(db_path)
    assert errors == {}
    return sqlite3.connect(db_path), stats, checked


def ends(db):
    return db.execute("SELECT from_node,to_node FROM segment ORDER BY way_id,seq").fetchall()


def kinds(db):
    return {k for (k,) in db.execute("SELECT kind FROM issue")}


def test_splits_at_several_junctions(tmp_path):
    db, _, stats = build(tmp_path, [(1, PATH, [1, 2, 3, 4, 5]), (2, PATH, [2, 10]),
                                    (3, PATH, [4, 11])])
    assert ends(db) == [(1, 2), (2, 4), (4, 5), (2, 10), (4, 11)]
    assert stats["junctions_degree_3_plus"] == 2
    assert stats["dead_ends"] == 4
    assert stats["components"] == 1


def test_crossing_without_shared_node_stays_separate(tmp_path):
    coords = {1: (0, 0), 2: (1000, 1000), 3: (0, 1000), 4: (1000, 0)}
    db, _, stats = build(tmp_path, [(1, PATH, [1, 2]), (2, PATH, [3, 4])], coords=coords)
    assert stats["components"] == 2


def test_isolated_loop(tmp_path):
    db, _, _ = build(tmp_path, [(1, PATH, [1, 2, 3, 1])])
    assert db.execute("SELECT from_node,to_node,is_loop FROM segment").fetchall() == [(1, 1, 1)]
    assert "self_touching_way" not in kinds(db)


def test_loop_with_junction(tmp_path):
    db, _, _ = build(tmp_path, [(1, PATH, [1, 2, 3, 4, 1]), (2, PATH, [3, 9])])
    assert ends(db) == [(1, 3), (3, 1), (3, 9)]


def test_lollipop_way(tmp_path):
    db, _, _ = build(tmp_path, [(1, PATH, [1, 2, 3, 4, 2])])
    assert ends(db) == [(1, 2), (2, 2)]
    assert "self_touching_way" in kinds(db)


def test_consecutive_repeat_is_collapsed(tmp_path):
    db, _, _ = build(tmp_path, [(1, PATH, [1, 2, 2, 3])])
    assert ends(db) == [(1, 3)]
    assert "duplicate_consecutive_node" in kinds(db)


def test_missing_location_is_not_bridged(tmp_path):
    db, _, stats = build(tmp_path, [(1, PATH, [1, 2, 3, 4, 5])], coords={3: None})
    assert ends(db) == [(1, 2), (4, 5)]
    assert stats["incomplete_ways"] == 1


def test_zero_length_piece_is_reported_not_emitted(tmp_path):
    db, _, _ = build(tmp_path, [(1, PATH, [1, 2]), (2, PATH, [2, 3])], coords={2: pt(1)})
    assert ends(db) == [(2, 3)]
    assert "zero_length_piece" in kinds(db)


def test_overlapping_ways_are_kept_and_flagged(tmp_path):
    db, _, _ = build(tmp_path, [(1, PATH, [1, 2]), (2, PATH, [2, 1])])
    assert len(ends(db)) == 2
    assert {"shared_edge", "duplicate_geometry"} <= kinds(db)


def test_parallel_paths_stay_distinct(tmp_path):
    db, _, _ = build(tmp_path, [(1, PATH, [1, 2, 3]), (2, PATH, [1, 4, 3])])
    assert ends(db) == [(1, 3), (1, 3)]
    assert kinds(db) == set()


def test_same_name_does_not_join(tmp_path):
    tags = {**PATH, "name": "Ridge Trail"}
    _, _, stats = build(tmp_path, [(1, tags, [1, 2]), (2, tags, [3, 4])])
    assert stats["components"] == 2


def test_junction_across_layers_is_flagged(tmp_path):
    db, _, _ = build(tmp_path, [(1, PATH, [1, 2, 3]),
                                (2, {**PATH, "bridge": "yes", "layer": "1"}, [4, 2, 5])])
    assert "junction_across_layers" in kinds(db)


def test_excluded_road_neither_splits_nor_connects(tmp_path):
    db, stats, checked = build(tmp_path, [
        (1, PATH, [1, 2, 3]), (2, PATH, [4, 5]), (3, {"highway": "primary"}, [2, 4])])
    assert ends(db) == [(1, 3), (4, 5)]
    assert checked["components"] == 2
    assert checked["connector_candidates"] == 1
    assert stats["excluded_highway_ways"] == {"highway:primary": 1}


def test_tagged_node_and_way_tags_are_preserved(tmp_path):
    tags = {"highway": "track", "tracktype": "grade3", "x:custom": "kept"}
    db, _, _ = build(tmp_path, [(1, tags, [1, 2, 3])],
                     nodes=[(2, {"barrier": "gate"}, pt(2)), (99, {"barrier": "gate"}, pt(99))])
    assert json.loads(db.execute("SELECT tags FROM way").fetchone()[0]) == tags
    assert db.execute("SELECT node_id,degree FROM node WHERE tags IS NOT NULL").fetchall() == [(2, 0)]


def test_geometry_round_trip(tmp_path):
    db, _, _ = build(tmp_path, [(1, PATH, [1, 2, 3])])
    ids, coords = db.execute("SELECT node_ids,coords FROM segment").fetchone()
    assert network.unpack_ids(ids) == [1, 2, 3]
    assert network.unpack_coords(coords) == [pt(1), pt(2), pt(3)]


def test_length():
    # 0.001 degrees of latitude is about 111.2 m.
    assert network.length_m([(0, 0), (10_000, 0)]) == pytest.approx(111.195, abs=0.01)


def test_identical_input_gives_identical_file(tmp_path):
    ways = [(1, PATH, [1, 2, 3]), (2, PATH, [2, 4])]
    build(tmp_path, ways, "a.sqlite")
    build(tmp_path, ways, "b.sqlite")
    assert (tmp_path / "a.sqlite").read_bytes() == (tmp_path / "b.sqlite").read_bytes()


@pytest.mark.parametrize("tags,keep", [
    ({"highway": "cycleway"}, True),
    ({"highway": "path", "access": "private"}, True),
    ({"highway": "service"}, True),
    ({"highway": "service", "service": "driveway"}, False),
    ({"highway": "service", "service": "driveway", "foot": "yes"}, True),
    ({"highway": "unclassified"}, False),
    ({"highway": "unclassified", "surface": "gravel"}, True),
    ({"highway": "residential", "surface": "gravel"}, False),
    ({"highway": "residential", "ref": "NF 9030"}, True),
    ({"highway": "secondary", "ref": "FR 23", "surface": "gravel"}, True),
    ({"highway": "motorway"}, False),
    ({"highway": "proposed"}, False),
])
def test_inclusion(tags, keep):
    assert rules.include(tags)[0] is keep


@pytest.mark.parametrize("tags,keep", [
    ({"highway": "unclassified", "name": "CG1500A"}, True),
    ({"highway": "residential", "ref": "CG-1500"}, True),
    ({"highway": "residential", "name": "B-1000 Road", "surface": "gravel"}, True),
    ({"highway": "road", "ref": "X 1;ML2000"}, True),
    ({"highway": "unclassified", "name": "CG1500A", "surface": "asphalt"}, False),
    ({"highway": "tertiary", "name": "CG1500A"}, False),
    ({"highway": "unclassified", "ref": "CR 1000"}, False),
    ({"highway": "residential", "name": "NE 1440"}, False),
    ({"highway": "residential", "name": "SR1000"}, False),
    ({"highway": "residential", "name": "A1234 Maple Street"}, False),
])
def test_resource_road_numbers(tags, keep):
    assert rules.include(tags)[0] is keep


def test_lifecycle_prefixed_ways_are_not_retained():
    for key in ("disused:highway", "abandoned:highway"):
        assert rules.include({key: "path"})[0] is False


@pytest.mark.parametrize("tags,status", [
    ({}, "unknown"),
    ({"access": "private"}, "restricted"),
    ({"access": "private", "foot": "yes"}, "allowed"),
    ({"access": "yes", "foot": "no"}, "prohibited"),
    ({"foot": "something"}, "unknown"),
])
def test_access(tags, status):
    assert rules.access(tags)[0] == status


@pytest.mark.parametrize("damage,error", [
    ("UPDATE segment SET length_m=0", "zero_length_segment"),
    ("DELETE FROM node WHERE node_id=1", "missing_endpoint_node"),
    ("DELETE FROM way", "missing_source_way"),
    ("UPDATE segment SET coords=x'00'", "invalid_geometry"),
    ("DELETE FROM segment WHERE seq=1", "way_reconstruction"),
    ("UPDATE node SET degree=9", "junction_degree_mismatch"),
])
def test_validator_detects_damage(tmp_path, damage, error):
    db, _, _ = build(tmp_path, [(1, PATH, [1, 2, 3]), (2, PATH, [2, 4])])
    db.execute(damage)
    db.commit()
    assert error in validate_network.check(tmp_path / "n.sqlite")[0]


@pytest.mark.parametrize("status,sha_ok,expected", [
    ("PASS", True, "PASS"), ("FAIL", True, "FAIL"), ("PASS", False, "FAIL")])
def test_build_requires_validated_source(tmp_path, status, sha_ok, expected):
    pbf = tmp_path / "x.pbf"
    pbf.write_bytes(b"synthetic")
    source = tmp_path / "validation.json"
    source.write_text(json.dumps({
        "status": status, "source_url": "u", "attribution": "a",
        "sha256": hashlib.sha256(b"synthetic").hexdigest() if sha_ok else "0" * 64}))
    out = tmp_path / "out" / "n.sqlite"
    report = build_network.run(pbf, source, out, tmp_path / "report",
                               lambda _: Source([(1, PATH, [1, 2])]), "test")
    assert report["status"] == expected
    assert out.exists() is (expected == "PASS")
    assert (tmp_path / "report" / "network.json").exists()
