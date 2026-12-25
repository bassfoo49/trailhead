"""Combine the main network and connector layer in memory, then test and report.

    python overlay.py --db wa-trail-network.sqlite --connector out/connector.sqlite --out out
"""
import argparse
import heapq
import json
from pathlib import Path

from build_connector import HERE, find_junctions, network, open_readonly, sha256

COLUMNS = ("segment_id, way_id, from_node, to_node, length_m, node_ids, coords, "
           "highway, access_status, access_tag")


def rows(db, where="", args=()):
    for r in db.execute(f"SELECT {COLUMNS} FROM segment {where}", args):
        yield dict(zip(COLUMNS.split(", "), r))


def shortest(segments, start, end):
    """Return [(segment, forward)] or None. Joins only at shared node ids."""
    graph = {}
    for s in segments:
        graph.setdefault(s["from_node"], []).append((s["to_node"], s, True))
        graph.setdefault(s["to_node"], []).append((s["from_node"], s, False))
    queue, seen, count = [(0.0, 0, start, [])], set(), 0
    while queue:
        distance, _, node, path = heapq.heappop(queue)
        if node == end:
            return path
        if node in seen:
            continue
        seen.add(node)
        for other, s, forward in graph.get(node, []):
            count += 1
            heapq.heappush(queue, (distance + s["length_m"], count, other,
                                   path + [(s, forward)]))
    return None


def analyse(main_path, connector_path, start, end, bridge_way):
    main, extra = open_readonly(main_path), open_readonly(connector_path)
    added = list(rows(extra))
    nodes = {n for s in added for n in network.unpack_ids(s["node_ids"])}
    junctions = find_junctions(main, nodes)

    def component(node):
        row = main.execute("SELECT component_id FROM segment WHERE from_node=? OR to_node=? "
                           "LIMIT 1", (node, node)).fetchone()
        if row is None:
            raise ValueError(f"node {node} is not a segment end in the main database")
        return row[0]

    a, b = component(start), component(end)
    touched = sorted({a, b, *junctions.values()})
    marks = ",".join("?" * len(touched))
    base = list(rows(main, f"WHERE component_id IN ({marks})", touched))
    main.close()
    extra.close()

    baseline = shortest(base, start, end)
    route = shortest(base + added, start, end)
    without_bridge = shortest([s for s in base + added if s["way_id"] != bridge_way],
                              start, end)
    removed = shortest(base, start, end)
    added_ids = {s["segment_id"] for s in added}
    return {
        "endpoint_components": [a, b],
        "components_touched_by_connector": sorted(set(junctions.values())),
        "junction_nodes": sorted(junctions),
        "baseline_connected": baseline is not None,
        "connector_connected": route is not None,
        "removed_connected": removed is not None,
        "connected_without_bridge": without_bridge is not None,
        "route": route,
        "length_m": sum(s["length_m"] for s, _ in route or []),
        "connector_length_used_m": sum(s["length_m"] for s, _ in route or []
                                       if s["segment_id"] in added_ids),
        "added": added,
    }


def geojson(result):
    added_ids = {s["segment_id"] for s in result["added"]}
    features = []
    for order, (s, forward) in enumerate(result["route"]):
        points = network.unpack_coords(s["coords"])
        if not forward:
            points = points[::-1]
        features.append({"type": "Feature", "geometry": {
            "type": "LineString",
            "coordinates": [[lon / 1e7, lat / 1e7] for lat, lon in points]},
            "properties": {
                "order": order, "segment_id": s["segment_id"], "way_id": s["way_id"],
                "highway": s["highway"], "access_status": s["access_status"],
                "access_tag": s["access_tag"], "supplemental": s["segment_id"] in added_ids,
                "verified_for_pedestrian_use": False}})
    return {"type": "FeatureCollection",
            "attribution": "(c) OpenStreetMap contributors, ODbL 1.0", "features": features}


def markdown(r, database_unchanged):
    lines = [
        "# Stevens Pass connector report", "",
        "**This route is NOT verified for actual pedestrian use.** It shows OSM shared-node",
        "connectivity only, not permission, safety, current condition or season.", "",
        f"- Endpoint components: {r['endpoint_components']}",
        f"- Components touched by connector: {r['components_touched_by_connector']}",
        f"- Baseline connected: {r['baseline_connected']}",
        f"- Connector enabled: {r['connector_connected']}",
        f"- Connector removed: {r['removed_connected']}",
        f"- Connected without the bridge: {r['connected_without_bridge']}",
        f"- Route length: {r['length_m']:.0f} m "
        f"({r['connector_length_used_m']:.0f} m on connector)",
        f"- Main database unchanged: {database_unchanged}", "",
        "| Segment | Highway | Metres | Access | Supplemental |", "|---|---|---|---|---|"]
    added_ids = {s["segment_id"] for s in r["added"]}
    for s, _ in r["route"] or []:
        lines.append(f"| {s['segment_id']} | {s['highway']} | {s['length_m']:.0f} | "
                     f"{s['access_status']} | {'yes' if s['segment_id'] in added_ids else ''} |")
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--db", required=True)
    parser.add_argument("--connector", default="out/connector.sqlite")
    parser.add_argument("--out", default="out")
    args = parser.parse_args()
    config = json.loads((HERE / "stevens_pass.json").read_text())

    before = sha256(args.db)
    result = analyse(args.db, args.connector, config["start_node"], config["end_node"],
                     config["bridge_way"])
    unchanged = sha256(args.db) == before
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    (out / "report.md").write_text(markdown(result, unchanged), encoding="utf-8")
    if result["route"]:
        (out / "route.geojson").write_text(json.dumps(geojson(result), indent=1),
                                           encoding="utf-8")
    print(markdown(result, unchanged))
    print("database matches recorded SHA-256:", before == config["database_sha256"])


if __name__ == "__main__":
    main()
