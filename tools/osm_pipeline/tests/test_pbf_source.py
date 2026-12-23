"""End to end through real pyosmium, using a tiny synthetic PBF."""
import os
import sqlite3

import pytest

if os.environ.get("REQUIRE_OSMIUM"):
    import osmium  # fail, do not skip, in CI
else:
    osmium = pytest.importorskip("osmium")

import network
import validate_network

OSM = """<?xml version='1.0' encoding='UTF-8'?>
<osm version="0.6">
 <node id="1" version="1" lat="47.0000000" lon="-122.0000000"/>
 <node id="2" version="1" lat="47.0010000" lon="-122.0000000"><tag k="barrier" v="gate"/></node>
 <node id="3" version="1" lat="47.0020000" lon="-122.0000000"/>
 <node id="4" version="1" lat="47.0010000" lon="-122.0010000"/>
 <way id="10" version="1"><nd ref="1"/><nd ref="2"/><nd ref="3"/><tag k="highway" v="path"/></way>
 <way id="11" version="1"><nd ref="2"/><nd ref="4"/><tag k="highway" v="footway"/></way>
 <way id="12" version="1"><nd ref="3"/><nd ref="999"/><tag k="highway" v="track"/></way>
 <way id="13" version="1"><nd ref="1"/><nd ref="3"/><tag k="waterway" v="stream"/></way>
</osm>
"""


def test_pbf_to_network(tmp_path):
    from osm_source import PbfSource

    xml, pbf = tmp_path / "t.osm", tmp_path / "t.osm.pbf"
    xml.write_text(OSM)
    with osmium.SimpleWriter(str(pbf)) as writer:
        for obj in osmium.FileProcessor(str(xml)):
            writer.add(obj)

    out = tmp_path / "n.sqlite"
    stats = network.build(PbfSource(pbf), out, {})
    assert validate_network.check(out)[0] == {}
    assert stats["retained_way_total"] == 3
    db = sqlite3.connect(out)
    assert db.execute("SELECT segment_id FROM segment ORDER BY way_id,seq").fetchall() == [
        ("10:0",), ("10:1",), ("11:0",)]
    assert db.execute("SELECT lat_e7,lon_e7 FROM node WHERE node_id=2").fetchone() == (
        470010000, -1220000000)
    assert db.execute("SELECT node_id FROM node WHERE tags IS NOT NULL").fetchall() == [(2,)]
    assert {k for (k,) in db.execute("SELECT kind FROM issue")} >= {"missing_node_location"}
