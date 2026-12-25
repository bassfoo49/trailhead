"""Synthetic tests always run. Real-data tests run when TRAILHEAD_DB and
TRAILHEAD_CONNECTOR point to the main database and the built connector."""
import json
import os

import pytest

from build_connector import HERE, build, network, open_readonly, sha256
from overlay import analyse, rows

CONFIG = json.loads((HERE / "stevens_pass.json").read_text())


def pt(x):
    return (477000000, -1210000000 + x * 1000)


class Source:
    """South: 1-2-3, bridge 3-4, footway 4-5. North: 8-9. Unrelated: 20-21."""
    ways = [(10, {"highway": "path"}, [1, 2, 3]),
            (11, {"highway": "footway", "bridge": "yes"}, [3, 4]),
            (12, {"highway": "footway"}, [4, 5]),
            (13, {"highway": "path"}, [8, 9]),
            (14, {"highway": "path"}, [20, 21])]

    def highway_way_refs(self):
        yield from self.ways

    def highway_ways(self):
        for way_id, tags, refs in self.ways:
            yield way_id, tags, refs, [pt(n) for n in refs]

    def tagged_nodes(self):
        return []


AISLE = (99, {"highway": "service", "service": "parking_aisle"}, [6, 5, 7, 8],
         [pt(n) for n in (6, 5, 7, 8)])


@pytest.fixture
def built(tmp_path):
    main, extra = tmp_path / "main.sqlite", tmp_path / "connector.sqlite"
    network.build(Source(), main, {})
    before = sha256(main)
    build([AISLE], main, extra, {})
    return main, extra, before


def test_connector_is_necessary_and_sufficient(built):
    main, extra, before = built
    r = analyse(main, extra, 1, 9, 11)
    assert not r["baseline_connected"]
    assert r["connector_connected"]
    assert not r["removed_connected"]
    assert not r["connected_without_bridge"]
    assert 11 in [s["way_id"] for s, _ in r["route"]]
    assert r["components_touched_by_connector"] == sorted(r["endpoint_components"])
    assert sha256(main) == before


def test_split_preserves_ids_and_geometry(built):
    db = open_readonly(built[1])
    pieces = sorted(rows(db), key=lambda s: s["segment_id"])
    assert [s["segment_id"] for s in pieces] == ["99:0", "99:1"]
    assert {s["way_id"] for s in pieces} == {99}
    ids = [network.unpack_ids(s["node_ids"]) for s in pieces]
    xy = [network.unpack_coords(s["coords"]) for s in pieces]
    assert ids[0] + ids[1][1:] == AISLE[2]
    assert xy[0] + xy[1][1:] == AISLE[3]
    assert {s["access_status"] for s in pieces} == {"unknown"}


def test_rejects_junction_inside_main_segment(built, tmp_path):
    bad = (98, AISLE[1], [2, 8], [pt(2), pt(8)])  # node 2 is mid-segment
    with pytest.raises(ValueError, match="inside main segment"):
        build([bad], built[0], tmp_path / "bad.sqlite", {})


real = pytest.mark.skipif(
    not (os.environ.get("TRAILHEAD_DB") and os.environ.get("TRAILHEAD_CONNECTOR")),
    reason="set TRAILHEAD_DB and TRAILHEAD_CONNECTOR")


@pytest.fixture(scope="module")
def actual():
    main, extra = os.environ["TRAILHEAD_DB"], os.environ["TRAILHEAD_CONNECTOR"]
    before = sha256(main)
    r = analyse(main, extra, CONFIG["start_node"], CONFIG["end_node"], CONFIG["bridge_way"])
    assert sha256(main) == before
    return r, extra


@real
def test_real_connectivity(actual):
    r, _ = actual
    assert not r["baseline_connected"] and not r["removed_connected"]
    assert r["connector_connected"] and not r["connected_without_bridge"]
    assert r["components_touched_by_connector"] == sorted(r["endpoint_components"])


@real
def test_real_route(actual):
    r, _ = actual
    route = [s for s, _ in r["route"]]
    assert CONFIG["bridge_way"] in [s["way_id"] for s in route]
    assert not any(s["highway"] == "trunk" for s in route)
    assert 1000 < r["length_m"] < 1200
    node = CONFIG["start_node"]
    for s, forward in r["route"]:
        ends = (s["from_node"], s["to_node"])[:: 1 if forward else -1]
        assert ends[0] == node
        node = ends[1]
    assert node == CONFIG["end_node"]


@real
def test_real_split(actual):
    db = open_readonly(actual[1])
    way_id, _, _, ids, coords = db.execute("SELECT * FROM way").fetchone()
    a, b = sorted(rows(db), key=lambda s: s["segment_id"])
    assert (a["segment_id"], b["segment_id"]) == (f"{way_id}:0", f"{way_id}:1")
    assert [a["to_node"]] == [b["from_node"]] == CONFIG["expected_split_nodes"]
    assert (network.unpack_ids(a["node_ids"])
            + network.unpack_ids(b["node_ids"])[1:]) == network.unpack_ids(ids)
    assert (network.unpack_coords(a["coords"])
            + network.unpack_coords(b["coords"])[1:]) == network.unpack_coords(coords)
    assert a["access_status"] == b["access_status"] == "unknown"
