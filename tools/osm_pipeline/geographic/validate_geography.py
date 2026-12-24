#!/usr/bin/env python3
"""Milestone 2B: read-only geographic diagnostics for the trail network."""
import argparse
import csv
import hashlib
import json
import re
import sys
import time
from collections import Counter, defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent)]
import dbadapter  # noqa: E402
import graph  # noqa: E402

POLICIES = {
    "geometric": set(),
    "without_prohibited": {"prohibited"},
    "without_prohibited_or_restricted": {"prohibited", "restricted"},
}
GAP_M = 30
MAX_LIST = 25


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def matches(seg, rx):
    return any(seg.get(k) and rx.search(str(seg[k])) for k in ("name", "ref"))


def label(seg):
    return seg.get("name") or seg.get("ref") or f"(unnamed {seg.get('highway') or 'way'})"


def overlaps(pts, box):
    s, w, n, e = box
    lats, lons = [p[0] for p in pts], [p[1] for p in pts]
    return min(lats) <= n and max(lats) >= s and min(lons) <= e and max(lons) >= w


def load(con, config):
    """One full pass: statewide connectivity and degrees, plus segments for each area."""
    areas = {a["id"]: [] for a in config["areas"]}
    names = {k: (re.compile(v, re.I), []) for k, v in config.get("statewide_names", {}).items()}
    uf, degree, total = graph.UnionFind(), Counter(), 0
    for seg in dbadapter.segments(con):
        total += 1
        uf.union(seg["a"], seg["b"])
        degree[seg["a"]] += 1
        degree[seg["b"]] += 1
        hits = [a["id"] for a in config["areas"] if overlaps(seg["pts"], a["bbox"])]
        wanted = [k for k, (rx, _) in names.items() if matches(seg, rx)]
        if hits or wanted:
            seg["m"] = graph.length_m(seg["pts"])
        for h in hits:
            areas[h].append(seg)
        for k in wanted:
            names[k][1].append(seg)
    return areas, {k: v[1] for k, v in names.items()}, uf, degree, total


def node_positions(segs):
    pos = {}
    for s in segs:
        pos[s["a"]], pos[s["b"]] = s["pts"][0], s["pts"][-1]
    return pos


def point(p):
    return [round(p[0], 6), round(p[1], 6)]


class Grid:
    """About 110 m x 80 m cells, enough for local proximity checks."""
    def __init__(self, segs):
        self.cells = defaultdict(set)
        for i, s in enumerate(segs):
            for a, b in zip(s["pts"], s["pts"][1:]):
                for y in range(int(min(a[0], b[0]) * 1000) - 0, int(max(a[0], b[0]) * 1000) + 1):
                    for x in range(int(min(a[1], b[1]) * 1000) - 1, int(max(a[1], b[1]) * 1000) + 1):
                        self.cells[y, x].add(i)

    def along(self, pts):
        """Everything sharing a cell with any part of the line, not only near its vertices."""
        out = set()
        for a, b in zip(pts, pts[1:]):
            for y in range(int(min(a[0], b[0]) * 1000), int(max(a[0], b[0]) * 1000) + 1):
                for x in range(int(min(a[1], b[1]) * 1000) - 1, int(max(a[1], b[1]) * 1000) + 1):
                    out |= self.cells.get((y, x), set())
        return out

    def near(self, p):
        y, x = int(p[0] * 1000), int(p[1] * 1000)
        return set().union(*(self.cells.get((y + i, x + j), set())
                             for i in (-1, 0, 1) for j in (-1, 0, 1)))


def find_gaps(segs, degree, local_comp, pos):
    grid, out = Grid(segs), []
    for node, p in pos.items():
        if degree[node] != 1:
            continue
        best = None
        for i in grid.near(p):
            if local_comp[segs[i]["a"]] == local_comp[node]:
                continue
            d = graph.point_to_line_m(p, segs[i]["pts"])
            if d <= GAP_M and (best is None or d < best[0]):
                best = (d, i)
        if best:
            here = next(s for s in segs if node in (s["a"], s["b"]))
            other = segs[best[1]]
            out.append({"dead_end_node": node, "at": point(p), "gap_m": round(best[0], 1),
                        "from_way": here["way"], "from": label(here),
                        "to_way": other["way"], "to": label(other), "to_access": other["access"]})
    return sorted(out, key=lambda g: g["gap_m"])


def _side(a, b, c):
    return (b[1] - a[1]) * (c[0] - a[0]) - (b[0] - a[0]) * (c[1] - a[1])


def unnoded_crossings(segs, focus):
    """Lines that properly cross without sharing an endpoint node (bridge, tunnel or mapping gap)."""
    grid, out, seen = Grid(segs), [], set()
    for i in focus:
        s = segs[i]
        others = grid.along(s["pts"])
        for j in others:
            t = segs[j]
            key = (min(i, j), max(i, j))
            if key in seen or {s["a"], s["b"]} & {t["a"], t["b"]}:
                continue
            seen.add(key)
            for a, b in zip(s["pts"], s["pts"][1:]):
                if any(_side(a, b, c) * _side(a, b, d) < 0 and _side(c, d, a) * _side(c, d, b) < 0
                       for c, d in zip(t["pts"], t["pts"][1:])):
                    out.append({"at": point(a), "ways": [s["way"], t["way"]],
                                "names": [label(s), label(t)],
                                "bridge_tags": [s.get("bridge"), t.get("bridge")]})
                    break
    return out


def resolve(options, groups, segs, pos):
    """First selector that matches wins. Returns (node set, how) or (set(), why not)."""
    failures = []
    for sel in options:
        if "junction" in sel:
            g1, g2 = sel["junction"]
            nodes = group_nodes(groups.get(g1, []), segs) & group_nodes(groups.get(g2, []), segs)
            if nodes:
                return nodes, f"shared node(s) of {g1} and {g2}"
            failures.append(f"no shared node between {g1} and {g2}")
        elif "group" in sel:
            nodes = group_nodes(groups.get(sel["group"], []), segs)
            if nodes and sel.get("extreme") == "south":
                return {min(nodes, key=lambda n: pos[n][0])}, f"southernmost node of {sel['group']}"
            if nodes:
                return nodes, f"any node of {sel['group']}"
            failures.append(f"group {sel['group']} not found")
        else:
            p, limit = sel["point"], sel.get("max_snap_m", 150)
            if pos:
                node = min(pos, key=lambda n: graph.metres(p, pos[n]))
                d = graph.metres(p, pos[node])
                if d <= limit:
                    return {node}, f"node {round(d)} m from seed point"
                failures.append(f"nearest node is {round(d)} m from seed point (limit {limit})")
    return set(), "; ".join(failures) or "nothing to select"


def group_nodes(indexes, segs):
    return {n for i in indexes for n in (segs[i]["a"], segs[i]["b"])}


def describe_path(path, segs):
    legs, access = [], Counter()
    for i in path:
        s = segs[i]
        access[s["access"]] += s["m"]
        if not legs or legs[-1]["name"] != label(s):
            legs.append({"name": label(s), "way_ids": [], "m": 0})
        if s["way"] not in legs[-1]["way_ids"]:
            legs[-1]["way_ids"].append(s["way"])
        legs[-1]["m"] += s["m"]
    for leg in legs:
        leg["m"] = round(leg["m"])
    return {"length_km": round(sum(access.values()) / 1000, 3),
            "km_by_access": {k: round(v / 1000, 3) for k, v in access.items()},
            "unnamed_m": sum(l["m"] for l in legs if l["name"].startswith("(unnamed")),
            "legs": legs, "segment_ids": [segs[i]["id"] for i in path]}


def run_route(spec, groups, segs, pos):
    allowed_idx = set(range(len(segs)))
    if spec.get("only_groups"):
        allowed_idx = {i for g in spec["only_groups"] for i in groups.get(g, [])}
    results = {}
    variants = dict(POLICIES, named_only=set())
    for policy, banned in variants.items():
        use = [segs[i] for i in sorted(allowed_idx)
               if segs[i]["access"] not in banned
               and (policy != "named_only" or segs[i].get("name") or segs[i].get("ref"))]
        adj = graph.adjacency(use)
        current, path, hows, failed, ends = None, [], [], None, None
        for n, options in enumerate(spec["waypoints"]):
            nodes, how = resolve(options, groups, segs, pos)
            hows.append(how)
            if not nodes:
                failed = f"waypoint {n + 1}: {how}"
                break
            if current is None:
                current = ends = nodes
                continue
            hit = graph.shortest(use, adj, current, nodes)
            if not hit:
                failed = f"no path for leg {n} ({how})"
                break
            path += hit[0]
            current = {hit[2]}
        result = {"connected": failed is None, "waypoints": hows}
        if failed:
            result["failure"] = failed
        else:
            result.update(describe_path(path, use))
            if policy == "geometric" and len(spec["waypoints"]) == 2:
                last = nodes
                result["disjoint_path_count"] = graph.disjoint_paths(adj, ends, last)
                result["alternatives"] = [describe_path(p, use)
                                          for p in graph.alternatives(use, adj, ends, last)]
                critical = []
                for i in dict.fromkeys(path):
                    trimmed = use[:i] + use[i + 1:]
                    if not graph.shortest(trimmed, graph.adjacency(trimmed), ends, last):
                        critical.append({"segment_id": use[i]["id"], "way_id": use[i]["way"],
                                         "name": label(use[i]), "bridge": use[i].get("bridge"),
                                         "at": point(use[i]["pts"][0])})
                result["single_points_of_failure"] = critical
        results[policy] = result
    return results


def analyse_area(area, segs, uf, degree, outdir):
    for s in segs:
        s.setdefault("m", graph.length_m(s["pts"]))
    pos = node_positions(segs)
    comps = graph.components(segs)
    local_comp = {}
    for n, members in enumerate(comps):
        for i in members:
            local_comp[segs[i]["a"]] = local_comp[segs[i]["b"]] = n
    groups = {k: [i for i, s in enumerate(segs) if matches(s, re.compile(v, re.I))]
              for k, v in area.get("groups", {}).items()}
    out = {"title": area["title"], "bbox": area["bbox"], "segments": len(segs),
           "km": round(sum(s["m"] for s in segs) / 1000, 2),
           "components_within_box": len(comps),
           "largest_component_segments": len(comps[0]) if comps else 0,
           "cycle_rank": len(segs) - len(pos) + len(comps),
           "junctions_3_plus": sum(1 for n in pos if degree[n] >= 3),
           "dead_ends": sum(1 for n in pos if degree[n] == 1),
           "segments_by_access": dict(Counter(s["access"] for s in segs))}

    out["groups"] = {}
    for name, idx in groups.items():
        members = [segs[i] for i in idx]
        nodes = group_nodes(idx, segs)
        out["groups"][name] = {
            "segments": len(idx), "km": round(sum(s["m"] for s in members) / 1000, 3),
            "names": sorted({label(s) for s in members}),
            "way_ids": sorted({s["way"] for s in members}),
            "highway": dict(Counter(str(s.get("highway")) for s in members)),
            "surface": dict(Counter(str(s.get("surface")) for s in members)),
            "access": dict(Counter(f"{s['access']} ({s.get('access_tag') or 'no tag'})" for s in members)),
            "local_components": sorted({local_comp[n] for n in nodes}),
            "statewide_components": len({uf.find(n) for n in nodes}),
            "junction_nodes": [{"node": n, "at": point(pos[n]), "degree": degree[n]}
                               for n in sorted(nodes, key=str) if degree[n] >= 3],
        }

    present = [g for g in groups if groups[g]]
    pairs = area.get("pairs") or [[a, b] for n, a in enumerate(present) for b in present[n + 1:]]
    out["group_links"] = []
    for a, b in pairs:
        na, nb = group_nodes(groups.get(a, []), segs), group_nodes(groups.get(b, []), segs)
        link = {"pair": [a, b]}
        if not na or not nb:
            link["result"] = "group not found: " + ", ".join(g for g, n in ((a, na), (b, nb)) if not n)
        elif na & nb:
            link["result"] = "shared node"
            link["nodes"] = [{"node": n, "at": point(pos[n])} for n in sorted(na & nb, key=str)]
        else:
            d, p = min(((graph.point_to_line_m(pos[n], segs[i]["pts"]), pos[n])
                        for x, y in ((na, b), (nb, a)) for n in x for i in groups[y]),
                       key=lambda t: t[0])
            link.update(result="no shared node", nearest_m=round(d, 1), near=point(p),
                        connected_via_other_segments=bool(
                            {local_comp[n] for n in na} & {local_comp[n] for n in nb}))
        out["group_links"].append(link)

    out["points"] = {}
    for name, p in area.get("points", {}).items():
        if segs:
            d, s = min(((graph.point_to_line_m(p, s["pts"]), s) for s in segs), key=lambda t: t[0])
            out["points"][name] = {"nearest_m": round(d, 1), "way_id": s["way"], "name": label(s),
                                   "access": s["access"]}

    out["routes"] = {r["id"]: run_route(r, groups, segs, pos) for r in area.get("routes", [])}
    gaps = find_gaps(segs, degree, local_comp, pos)
    out["possible_missing_connections"] = {"count": len(gaps), "nearest": gaps[:MAX_LIST]}
    focus = sorted({i for idx in groups.values() for i in idx})
    crossings = unnoded_crossings(segs, focus)
    out["unnoded_crossings_on_named_groups"] = {"count": len(crossings), "items": crossings[:MAX_LIST]}
    shapes = Counter(min(tuple(s["pts"]), tuple(reversed(s["pts"]))) for s in segs)
    out["geometry_flags"] = {
        "duplicate_geometry": sum(c - 1 for c in shapes.values() if c > 1),
        "self_loops": sum(s["a"] == s["b"] for s in segs),
        "under_1m": sum(s["m"] < 1 for s in segs),
        "vertex_jump_over_500m": sorted({s["way"] for s in segs if any(
            graph.metres(a, b) > 500 for a, b in zip(s["pts"], s["pts"][1:]))})[:MAX_LIST],
    }
    write_area_files(outdir / "areas", area["id"], segs, groups, pos, degree, local_comp)
    return out


def write_area_files(folder, area_id, segs, groups, pos, degree, local_comp):
    folder.mkdir(parents=True, exist_ok=True)
    member = defaultdict(list)
    for g, idx in groups.items():
        for i in idx:
            member[i].append(g)
    cols = ["segment_id", "way_id", "from_node", "to_node", "name", "ref", "highway", "surface",
            "access", "access_tag", "length_m", "local_component", "groups"]
    feats = []
    with open(folder / f"{area_id}_segments.csv", "w", newline="", encoding="utf-8") as fh:
        writer = csv.writer(fh)
        writer.writerow(cols)
        for i, s in enumerate(segs):
            row = [s["id"], s["way"], s["a"], s["b"], s.get("name"), s.get("ref"), s.get("highway"),
                   s.get("surface"), s["access"], s.get("access_tag"), round(s["m"], 1),
                   local_comp[s["a"]], "|".join(member[i])]
            writer.writerow(row)
            feats.append({"type": "Feature", "properties": dict(zip(cols, row)),
                          "geometry": {"type": "LineString",
                                       "coordinates": [[round(p[1], 6), round(p[0], 6)] for p in s["pts"]]}})
    with open(folder / f"{area_id}_junctions.csv", "w", newline="", encoding="utf-8") as fh:
        writer = csv.writer(fh)
        writer.writerow(["node", "lat", "lon", "degree"])
        writer.writerows([n, *point(p), degree[n]] for n, p in pos.items() if degree[n] >= 3)
    (folder / f"{area_id}.geojson").write_text(
        json.dumps({"type": "FeatureCollection", "attribution": "(c) OpenStreetMap contributors, ODbL",
                    "features": feats}, separators=(",", ":")))


def statewide(names, uf):
    out = {}
    for key, segs in names.items():
        comps = defaultdict(list)
        for s in segs:
            comps[uf.find(s["a"])].append(s)
        rows = []
        for members in comps.values():
            pts = [p for s in members for p in (s["pts"][0], s["pts"][-1])]
            rows.append({"segments": len(members), "km": round(sum(s["m"] for s in members) / 1000, 2),
                         "centre": point((sum(p[0] for p in pts) / len(pts), sum(p[1] for p in pts) / len(pts))),
                         "south_north": [round(min(p[0] for p in pts), 4), round(max(p[0] for p in pts), 4)],
                         "example_way": members[0]["way"]})
        rows.sort(key=lambda r: -r["km"])
        out[key] = {"segments": len(segs), "km": round(sum(r["km"] for r in rows), 2),
                    "network_components": len(rows), "largest": rows[:MAX_LIST]}
    return out


def markdown(rep):
    L = ["# Geographic validation (Milestone 2B)", "",
         f"- Database SHA-256: `{rep['database_sha256']}`",
         f"- Segments scanned: {rep['segments_scanned']:,}; scan {rep['scan_seconds']} s, total {rep['total_seconds']} s",
         "- Findings describe mapped OSM geometry and tags only. They do not show that a route is safe, "
         "legal, open or maintained.", ""]
    for aid, a in rep["areas"].items():
        L += [f"## {a['title']}", "",
              f"{a['segments']} segments, {a['km']} km, {a['components_within_box']} components in box, "
              f"{a['junctions_3_plus']} junctions, {a['dead_ends']} dead ends, cycle rank {a['cycle_rank']}.",
              f"Access (segments): {a['segments_by_access']}", ""]
        if a["groups"]:
            L += ["| Group | Segments | km | Ways | Names | Access |", "|---|---|---|---|---|---|"]
            for g, v in a["groups"].items():
                ways = ", ".join(map(str, v["way_ids"][:8])) + (" ..." if len(v["way_ids"]) > 8 else "")
                L.append(f"| {g} | {v['segments']} | {v['km']} | {ways} | {'; '.join(v['names'][:5])} | {v['access']} |")
            L.append("")
        for link in a["group_links"]:
            extra = ""
            if link["result"] == "shared node":
                extra = " at " + ", ".join(str(n["at"]) for n in link["nodes"][:4])
            elif "nearest_m" in link:
                extra = f" (nearest {link['nearest_m']} m; connected via other segments: {link['connected_via_other_segments']})"
            L.append(f"- {link['pair'][0]} / {link['pair'][1]}: {link['result']}{extra}")
        for name, p in a["points"].items():
            L.append(f"- {name} seed point: {p['nearest_m']} m from way {p['way_id']} ({p['name']}, access {p['access']})")
        for rid, policies in a["routes"].items():
            L += ["", f"### Route test: {rid}", ""]
            for policy, r in policies.items():
                if r["connected"]:
                    L.append(f"- **{policy}**: connected, {r['length_km']} km, access km {r['km_by_access']}, unnamed {r['unnamed_m']} m, "
                             f"barrier/access nodes {len(r['barrier_and_access_nodes'])}, conditional ways {r['conditional_access_ways']}, "
                             f"lifecycle ways {r['lifecycle_ways']}")
                else:
                    L.append(f"- **{policy}**: NOT connected: {r['failure']}")
            geo = policies["geometric"]
            if geo["connected"]:
                L += ["", "Waypoints used: " + "; ".join(geo["waypoints"]), "",
                      "Shortest geometric path: " + " → ".join(f"{l['name']} ({l['m']} m)" for l in geo["legs"])]
                if "disjoint_path_count" in geo:
                    L += ["", f"Segment-disjoint paths (max 5): {geo['disjoint_path_count']}. "
                              f"Segments whose loss disconnects the route: {len(geo['single_points_of_failure'])}."]
                    for n, alt in enumerate(geo["alternatives"], 1):
                        L.append(f"  {n}. {alt['length_km']} km via " + ", ".join(dict.fromkeys(l["name"] for l in alt["legs"])))
        gaps = a["possible_missing_connections"]
        L += ["", f"Possible missing connections (dead end within {GAP_M} m of another component): {gaps['count']}"]
        L += [f"- {g['gap_m']} m at {g['at']}: way {g['from_way']} {g['from']} → way {g['to_way']} {g['to']} ({g['to_access']})"
              for g in gaps["nearest"][:8]]
        L += [f"Barrier/access nodes: {a['barrier_and_access_nodes']['count']}; build issues: {a['build_issues']['by_kind']}"]
        L += [f"Unnoded crossings on named groups: {a['unnoded_crossings_on_named_groups']['count']}",
              f"Geometry flags: {a['geometry_flags']}", ""]
        for note in rep["external_notes"]:
            if note["area"] == aid:
                L.append(f"> Outside the network (checked {note['checked']}): {note['note']} {note['url']}")
        L.append("")
    for key, found in rep["way_tag_search"].items():
        L += [f"## Way tag search: {key}", ""]
        L += [f"- way {w['way_id']} ({w['include_rule']}): `{json.dumps(w['tags'])}`" for w in found] or [
            "- No retained way matches. It was excluded, is named differently, or is not mapped."]
        L.append("")
    c = rep["connector_candidates"]
    L += ["## Excluded-road connector candidates", "",
          f"{c['total']:,} statewide. **They cannot be assigned to a test area or used to explain a gap:** "
          "the database stores no node ids or geometry for them.", ""]
    L += [f"- {r['highway']} ({r['reason']}): {r['ways']:,} ways" for r in c["by_highway"][:10]] + [""]
    L += ["## Statewide same-name checks", "", "| Key | Segments | km | Components | Largest km |", "|---|---|---|---|---|"]
    L += [f"| {k} | {v['segments']} | {v['km']} | {v['network_components']} | {v['largest'][0]['km'] if v['largest'] else 0} |"
          for k, v in rep["statewide_names"].items()]
    L += ["", "## Limits", "",
          "- Route tests use only segments inside each box; a failure can mean the path leaves the box.",
          "- Direction and foot one-way rules are ignored. Elevation and trail condition are not evaluated.",
          "- Excluded roads are not in route tests and their location is not stored. "
          "A gap may be an excluded road, driveway or parking aisle, and cannot be confirmed here.",
          "- Maintenance status is not derived from the network."]
    return "\n".join(L) + "\n"


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("database")
    ap.add_argument("--out-dir", default="geo-report")
    ap.add_argument("--expected-sha256")
    ap.add_argument("--areas", default=str(HERE / "areas.json"))
    args = ap.parse_args(argv)
    start = time.time()
    out = Path(args.out_dir)
    out.mkdir(parents=True, exist_ok=True)
    digest = sha256(args.database)
    if args.expected_sha256 and digest != args.expected_sha256.strip().lower():
        print(f"SHA-256 mismatch: got {digest}", file=sys.stderr)
        return 1
    config = json.loads(Path(args.areas).read_text())
    con = dbadapter.connect(args.database)
    (out / "schema.json").write_text(json.dumps(dbadapter.inspect(con), indent=1, default=str))
    t = time.time()
    try:
        dbadapter.check_schema(con)
        areas, names, uf, degree, total = load(con, config)
    except dbadapter.SchemaError as exc:
        print(f"Database does not match schema v1: {exc}. See {out / 'schema.json'}.", file=sys.stderr)
        return 2
    scan = round(time.time() - t, 1)
    rep = {"database_sha256": digest, "segments_scanned": total, "scan_seconds": scan,
           "way_tag_search": {k: dbadapter.way_search(con, v)
                              for k, v in config.get("way_tag_search", {}).items()},
           "external_notes": config.get("external_notes", []),
           "areas": {a["id"]: analyse_area(a, areas[a["id"]], uf, degree, out) for a in config["areas"]},
           "statewide_names": statewide(names, uf)}
    for a in config["areas"]:
        segs, result = areas[a["id"]], rep["areas"][a["id"]]
        by_id = {x["id"]: x for x in segs}
        tagged = dbadapter.tagged_nodes(con, {n for x in segs for n in dbadapter.node_ids(x["node_ids"])})
        result["barrier_and_access_nodes"] = {"count": len(tagged), "items": list(tagged.values())[:200]}
        for policies in result["routes"].values():
            for route in policies.values():
                if route["connected"]:
                    used = [by_id[i] for i in route["segment_ids"]]
                    ids = dict.fromkeys(n for x in used for n in dbadapter.node_ids(x["node_ids"]))
                    route["barrier_and_access_nodes"] = [tagged[n] for n in ids if n in tagged]
                    route["conditional_access_ways"] = sorted({x["way"] for x in used if x["has_conditional"]})
                    route["lifecycle_ways"] = sorted({x["way"] for x in used if x["lifecycle"]})
        area_nodes = {n for x in segs for n in dbadapter.node_ids(x["node_ids"])}
        result["build_issues"] = dbadapter.issues(con, {x["way"] for x in segs}, area_nodes)
    rep["connector_candidates"] = dbadapter.connector_summary(con)
    con.close()
    if sha256(args.database) != digest:
        print("Database changed during validation", file=sys.stderr)
        return 1
    rep["total_seconds"] = round(time.time() - start, 1)
    (out / "geographic_validation.json").write_text(json.dumps(rep, indent=1))
    (out / "geographic_validation.md").write_text(markdown(rep), encoding="utf-8")
    print(f"Wrote {out}: {total:,} segments scanned in {scan} s")
    return 0


if __name__ == "__main__":
    sys.exit(main())
