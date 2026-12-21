#!/usr/bin/env python3
"""
Turns a QGIS catalog export (CSV + GeoPackage of the dissolved layer, linked by trail_id) into the three files the app ships:

  <region>-hiking-catalog-<version>.csv    the catalog, with distance_miles recomputed from the real lines
  <region>-hiking-geometry-<version>.csv   trail_id, polylines, points, fit_s, fit_w, fit_n, fit_e, clusters, spread_mi
  <region>-hiking-links-<version>.csv      trail_a, trail_b, kind, lat, lon, shared   (where two trails meet)

Links are junctions only: two trails are linked where they share a point (a vertex with identical coordinates), which is how
OpenStreetMap joins ways. They are computed from the original, unsimplified lines, never from the simplified ones the app draws.
Nothing is inferred from names or from lines that merely pass close to each other.

Why the lengths are recomputed: the lengths in the v2.1/v2.2 exports were measured in Web Mercator, which stretches
distances by 1/cos(latitude) (about 1.49x in Washington). The original value is kept in distance_miles_original.
Why trail ids must come from one export: ids are renumbered on every export, so a catalog and its geometry are a pair.

Python 3 standard library only (QGIS's own Python is fine).

  python prepare_trail_geometry.py --catalog wa_trails_catalog_v2_2.csv --gpkg wa_trails_catalog_v2_2_geometry.gpkg ^
      --region wa --version v2.2 --out app/src/main/assets/catalog
"""
import argparse, collections, csv, math, os, sqlite3, struct, sys

TOLERANCE_M = 3.0          # straight-line simplification, about the width of a trail
MAX_POINTS_PER_TRAIL = 12_000   # a very long trail is simplified harder rather than drawn with 50,000 points
SPLIT_CELL_DEG = 0.0025    # pieces closer than about 250 m count as one cluster
EARTH_RADIUS_M = 6371008.8  # the same sphere the app's distance maths uses
METRES_PER_MILE = 1609.344


# ---------- GeoPackage reading ----------
def parse_wkb(b, off):
    e = '<' if b[off] == 1 else '>'
    off += 1
    t = struct.unpack_from(e + 'I', b, off)[0]
    off += 4
    base, dim = t % 1000, t // 1000
    n_ord = {0: 2, 1: 3, 2: 3, 3: 4}.get(dim, 2)
    if base == 2:
        n = struct.unpack_from(e + 'I', b, off)[0]
        off += 4
        pts = []
        for _ in range(n):
            v = struct.unpack_from(e + 'd' * n_ord, b, off)
            off += 8 * n_ord
            pts.append((v[0], v[1]))
        return [pts], off
    if base == 5:
        n = struct.unpack_from(e + 'I', b, off)[0]
        off += 4
        parts = []
        for _ in range(n):
            sub, off = parse_wkb(b, off)
            parts += sub
        return parts, off
    raise ValueError("unsupported geometry type %d" % t)


def parse_gpkg_geometry(blob):
    b = bytes(blob)
    if b[:2] != b'GP':
        raise ValueError("not a GeoPackage geometry")
    env = (b[3] >> 1) & 7
    return parse_wkb(b, 8 + {0: 0, 1: 32, 2: 48, 3: 48, 4: 64}[env])[0]


def read_gpkg(path):
    db = sqlite3.connect(path)
    table, srs = db.execute("select table_name, srs_id from gpkg_contents where data_type='features'").fetchone()
    if srs != 4326:
        sys.exit("The GeoPackage must be in WGS 84 (EPSG:4326), but it is EPSG:%s. Re-export it as 4326." % srs)
    geom_col = db.execute("select column_name from gpkg_geometry_columns where table_name=?", (table,)).fetchone()[0]
    out = {}
    for tid, blob in db.execute("select trail_id, %s from %s" % (geom_col, table)):
        if tid in out:
            sys.exit("trail_id %s appears twice in the GeoPackage; the layer must be dissolved to one feature per trail" % tid)
        out[int(tid)] = parse_gpkg_geometry(blob)
    return out


# ---------- geometry maths ----------
def haversine_m(lat1, lon1, lat2, lon2):
    p = math.radians
    h = math.sin(p(lat2 - lat1) / 2) ** 2 + math.cos(p(lat1)) * math.cos(p(lat2)) * math.sin(p(lon2 - lon1) / 2) ** 2
    return 2 * EARTH_RADIUS_M * math.asin(math.sqrt(h))


def length_m(part):
    return sum(haversine_m(part[i][1], part[i][0], part[i + 1][1], part[i + 1][0]) for i in range(len(part) - 1))


def simplify(part, tol_m):
    """Douglas-Peucker on a locally flat projection; the first and last points are always kept."""
    n = len(part)
    if n <= 2:
        return list(part)
    k = math.cos(math.radians(sum(p[1] for p in part) / n)) * 111320.0
    xy = [(x * k, y * 110540.0) for x, y in part]
    keep = [False] * n
    keep[0] = keep[-1] = True
    stack = [(0, n - 1)]
    while stack:
        a, b = stack.pop()
        if b <= a + 1:
            continue
        ax, ay = xy[a]
        bx, by = xy[b]
        dx, dy = bx - ax, by - ay
        den = dx * dx + dy * dy
        far, far_i = -1.0, -1
        for i in range(a + 1, b):
            px, py = xy[i]
            if den == 0:
                d = math.hypot(px - ax, py - ay)
            else:
                t = ((px - ax) * dx + (py - ay) * dy) / den
                t = 0.0 if t < 0 else (1.0 if t > 1 else t)
                d = math.hypot(px - (ax + t * dx), py - (ay + t * dy))
            if d > far:
                far, far_i = d, i
        if far > tol_m:
            keep[far_i] = True
            stack.append((a, far_i))
            stack.append((far_i, b))
    return [part[i] for i in range(n) if keep[i]]


def encode_polyline(points):
    out, last_lat, last_lon = [], 0, 0
    for lon, lat in points:
        la, lo = int(round(lat * 1e5)), int(round(lon * 1e5))
        for v in (la - last_lat, lo - last_lon):
            v = ~(v << 1) if v < 0 else v << 1
            while v >= 0x20:
                out.append(chr((0x20 | (v & 0x1f)) + 63))
                v >>= 5
            out.append(chr(v + 63))
        last_lat, last_lon = la, lo
    return ''.join(out)


def clusters(parts):
    """Groups the pieces that touch or lie within a few hundred metres of each other."""
    parent = list(range(len(parts)))

    def find(a):
        while parent[a] != a:
            parent[a] = parent[parent[a]]
            a = parent[a]
        return a
    grid = {}
    for k, p in enumerate(parts):
        step = max(1, len(p) // 60)
        for x, y in p[::step] + [p[-1]]:
            c = (int(x / SPLIT_CELL_DEG), int(y / SPLIT_CELL_DEG))
            for dx in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    o = grid.get((c[0] + dx, c[1] + dy))
                    if o is not None:
                        parent[find(k)] = find(o)
            grid[c] = k
    groups = collections.defaultdict(list)
    for k in range(len(parts)):
        groups[find(k)].append(k)
    return list(groups.values())


def cluster_info(parts):
    """How many separate places the pieces fall in, and the largest distance (miles) between two of those places."""
    if len(parts) < 2:
        return 1, 0.0
    groups = clusters(parts)
    if len(groups) < 2:
        return 1, 0.0
    centres = []
    for g in groups:
        xs = [x for k in g for x, y in parts[k]]
        ys = [y for k in g for x, y in parts[k]]
        centres.append(((min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2))
    far = max(haversine_m(a[1], a[0], b[1], b[0]) for i, a in enumerate(centres) for b in centres[i + 1:])
    return len(groups), far / METRES_PER_MILE


def build_links(geoms, valid_ids):
    """
    One row per place where two trails share a point. Shared points that lie within a few hundred metres of each other
    (two trails that run together for a stretch) are one place, and `shared` says how many points make it up.
    """
    owners = collections.defaultdict(set)
    for tid in valid_ids:
        for part in geoms[tid]:
            for x, y in part:
                owners[(round(x, 7), round(y, 7))].add(tid)
    pair_points = collections.defaultdict(list)
    for (x, y), ids in owners.items():
        if len(ids) > 1:
            ids = sorted(ids)
            for i in range(len(ids)):
                for j in range(i + 1, len(ids)):
                    pair_points[(ids[i], ids[j])].append((y, x))
    rows = []
    for (a, b), pts in sorted(pair_points.items()):
        parent = list(range(len(pts)))

        def find(k):
            while parent[k] != k:
                parent[k] = parent[parent[k]]
                k = parent[k]
            return k
        cell = {}
        for k, (lat, lon) in enumerate(pts):
            c = (int(lat / SPLIT_CELL_DEG), int(lon / SPLIT_CELL_DEG))
            for dx in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    o = cell.get((c[0] + dx, c[1] + dy))
                    if o is not None:
                        parent[find(k)] = find(o)
            cell[c] = k
        groups = collections.defaultdict(list)
        for k in range(len(pts)):
            groups[find(k)].append(k)
        for members in groups.values():
            mlat = sum(pts[k][0] for k in members) / len(members)
            mlon = sum(pts[k][1] for k in members) / len(members)
            # report a real shared point: the one nearest the middle of the place
            best = min(members, key=lambda k: (pts[k][0] - mlat) ** 2 + (pts[k][1] - mlon) ** 2)
            rows.append((a, b, 'junction', pts[best][0], pts[best][1], len(members)))
    return rows


def fit_box(parts, lat, lon):
    """The bounding box of the cluster of pieces that contains the trail's search point."""
    groups = clusters(parts) if len(parts) > 1 else [[0]]
    best, best_d = groups[0], float('inf')
    for g in groups:
        for k in g:
            for x, y in parts[k]:
                d = (x - lon) ** 2 + (y - lat) ** 2
                if d < best_d:
                    best, best_d = g, d
    xs = [x for k in best for x, y in parts[k]]
    ys = [y for k in best for x, y in parts[k]]
    return min(ys), min(xs), max(ys), max(xs)


# ---------- main ----------
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--catalog', required=True)
    ap.add_argument('--gpkg', required=True)
    ap.add_argument('--region', required=True)
    ap.add_argument('--version', required=True)
    ap.add_argument('--out', required=True)
    a = ap.parse_args()

    geoms = read_gpkg(a.gpkg)
    with open(a.catalog, encoding='utf-8-sig', newline='') as f:
        reader = csv.DictReader(f)
        fields = reader.fieldnames
        rows = list(reader)
    ids = {int(r['trail_id']) for r in rows}
    if ids != set(geoms):
        sys.exit("trail_id mismatch: %d only in the catalog, %d only in the GeoPackage"
                 % (len(ids - set(geoms)), len(set(geoms) - ids)))

    os.makedirs(a.out, exist_ok=True)
    geo_path = os.path.join(a.out, "%s-hiking-geometry-%s.csv" % (a.region, a.version))
    cat_path = os.path.join(a.out, "%s-hiking-catalog-%s.csv" % (a.region, a.version))
    stats = collections.Counter()

    with open(geo_path, 'w', encoding='utf-8', newline='') as gf:
        gw = csv.writer(gf, lineterminator='\n')
        gw.writerow(['trail_id', 'polylines', 'points', 'fit_s', 'fit_w', 'fit_n', 'fit_e', 'clusters', 'spread_mi'])
        for r in rows:
            tid = int(r['trail_id'])
            parts = [p for p in geoms[tid] if len(p) >= 2]
            true_miles = sum(length_m(p) for p in parts) / METRES_PER_MILE
            r['distance_miles_original'] = r['distance_miles']
            r['distance_miles'] = '%.2f' % true_miles
            if not parts:
                stats['no geometry'] += 1
                continue
            tol = TOLERANCE_M
            while True:
                simple = [s for s in (simplify(p, tol) for p in parts) if len(s) >= 2]
                total = sum(len(s) for s in simple)
                if total <= MAX_POINTS_PER_TRAIL or tol > 200:
                    break
                tol *= 2
            if tol > TOLERANCE_M:
                stats['simplified harder than %.0f m' % TOLERANCE_M] += 1
            s, w, n, e = fit_box(parts, float(r['search_lat']), float(r['search_lon']))
            n_clusters, spread = cluster_info(parts)
            if n_clusters > 1:
                stats['trails in 2+ separate places'] += 1
            gw.writerow([tid, ' '.join(encode_polyline(p) for p in simple), total, '%.5f' % s, '%.5f' % w, '%.5f' % n, '%.5f' % e, n_clusters, '%.1f' % spread])
            stats['trails'] += 1
            stats['vertices before'] += sum(len(p) for p in parts)
            stats['vertices after'] += total

    # trails whose name is junk (fewer than two letters or digits) are not in the app's catalog, so they get no links either
    valid = [int(r['trail_id']) for r in rows if sum(c.isalnum() for c in r['name']) >= 2 and geoms[int(r['trail_id'])]]
    links = build_links({t: [p for p in geoms[t] if len(p) >= 2] for t in valid}, valid)
    links_path = os.path.join(a.out, "%s-hiking-links-%s.csv" % (a.region, a.version))
    with open(links_path, 'w', encoding='utf-8', newline='') as lf:
        lw = csv.writer(lf, lineterminator='\n')
        lw.writerow(['trail_a', 'trail_b', 'kind', 'lat', 'lon', 'shared'])
        for ta, tb, kind, lat, lon, shared in links:
            lw.writerow([ta, tb, kind, '%.6f' % lat, '%.6f' % lon, shared])
    stats['link rows (places where two trails meet)'] = len(links)
    stats['distinct trail pairs linked'] = len({(x[0], x[1]) for x in links})

    out_fields = fields + (['distance_miles_original'] if 'distance_miles_original' not in fields else [])
    with open(cat_path, 'w', encoding='utf-8', newline='') as cf:
        cw = csv.DictWriter(cf, fieldnames=out_fields, lineterminator='\n')
        cw.writeheader()
        cw.writerows(rows)

    print("wrote", cat_path, os.path.getsize(cat_path), "bytes")
    print("wrote", geo_path, os.path.getsize(geo_path), "bytes")
    print("wrote", links_path, os.path.getsize(links_path), "bytes")
    for k, v in stats.items():
        print("  %-34s %s" % (k, v))


if __name__ == '__main__':
    main()
