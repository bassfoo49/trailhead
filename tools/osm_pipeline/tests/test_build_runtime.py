import hashlib
import json
import sqlite3
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import build_runtime
from network import SCHEMA, pack_coords, pack_ids


def make_source(path):
    db = sqlite3.connect(path)
    db.executescript(SCHEMA)
    db.execute("INSERT INTO way VALUES(1,'x','{}',x'00',1)")
    coords = [(450000000, -1220000000), (450010000, -1219990000)]
    db.execute("INSERT INTO segment(segment_id,way_id,seq,from_node,to_node,from_index,to_index,length_m,"
               "is_loop,node_ids,coords,highway,access_status,has_conditional) "
               "VALUES('s1',1,0,1,2,0,1,135.0,0,?,?,'path','unknown',0)", (pack_ids([1, 2]), pack_coords(coords)))
    db.commit()
    db.close()


class BuildRuntimeTest(unittest.TestCase):
    def test_database_manifest_and_untouched_source(self):
        with tempfile.TemporaryDirectory() as tmp:
            source = Path(tmp) / "network.sqlite"
            make_source(source)
            before = source.read_bytes()
            target, manifest_path = build_runtime.build(source, Path(tmp) / "out", "WA", "v1")
            manifest = json.loads(manifest_path.read_text())
            self.assertEqual(before, source.read_bytes())
            self.assertEqual(hashlib.sha256(target.read_bytes()).hexdigest(), manifest["sha256"])
            self.assertEqual((1, target.stat().st_size), (manifest["segmentCount"], manifest["sizeBytes"]))
            db = sqlite3.connect(target)
            found = db.execute(
                "SELECT k.segment_id FROM segment_rtree r JOIN segment_key k ON k.key=r.key "
                "WHERE r.max_lat>=45.0 AND r.min_lat<=45.0005 AND r.max_lon>=-122.0 AND r.min_lon<=-121.9995"
            ).fetchall()
            db.close()
            self.assertEqual([("s1",)], found)
            with self.assertRaises(FileExistsError):
                build_runtime.build(source, Path(tmp) / "out", "WA", "v1")

    def test_only_approved_connectors_are_included(self):
        with tempfile.TemporaryDirectory() as tmp:
            source, connector = Path(tmp) / "network.sqlite", Path(tmp) / "connector.sqlite"
            make_source(source)
            db = sqlite3.connect(connector)
            db.executescript(
                "CREATE TABLE meta(key TEXT, value TEXT);"
                "CREATE TABLE way(way_id INTEGER, excluded_reason TEXT, tags TEXT);"
                "CREATE TABLE segment(segment_id TEXT, way_id INTEGER, seq INTEGER, from_node INTEGER, "
                "to_node INTEGER, length_m REAL, coords BLOB, highway TEXT, access_status TEXT);")
            db.execute("INSERT INTO meta VALUES('database_sha256',?)", (build_runtime.file_sha256(source),))
            coords = pack_coords([(450010000, -1219990000), (450020000, -1219980000)])
            for way in (7, 8):
                db.execute("INSERT INTO way VALUES(?,'service','{}')", (way,))
                db.execute("INSERT INTO segment VALUES(?,?,0,2,3,135.0,?,'service','unknown')",
                           (f"{way}:0", way, coords))
            db.commit()
            db.close()

            def ids(name, **options):
                target, manifest = build_runtime.build(source, Path(tmp) / name, "WA", "v", **options)
                out = sqlite3.connect(target)
                found = [r[0] for r in out.execute("SELECT segment_id FROM connector")]
                out.close()
                self.assertEqual(len(found), json.loads(manifest.read_text())["connectorCount"])
                return found

            self.assertEqual([], ids("none", connector=connector))
            self.assertEqual(["connector:7:0"], ids("one", connector=connector, approve=[7]))
            with self.assertRaises(ValueError):
                ids("missing", connector=connector, approve=[9])


if __name__ == "__main__":
    unittest.main()
