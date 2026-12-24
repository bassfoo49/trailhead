"""Small diagnostic graph functions. Undirected; this is not a routing engine."""
import heapq
import math
from collections import defaultdict, deque


def metres(p, r):
    x = math.radians(r[1] - p[1]) * math.cos(math.radians((p[0] + r[0]) / 2))
    y = math.radians(r[0] - p[0])
    return 6371008.8 * math.hypot(x, y)


def length_m(pts):
    return sum(metres(a, b) for a, b in zip(pts, pts[1:]))


def point_to_line_m(p, pts):
    k = 111195.0
    c = math.cos(math.radians(p[0]))
    best = math.inf
    for a, b in zip(pts, pts[1:]):
        ax, ay = (a[1] - p[1]) * k * c, (a[0] - p[0]) * k
        dx, dy = (b[1] - a[1]) * k * c, (b[0] - a[0]) * k
        d = dx * dx + dy * dy
        t = 0 if d == 0 else max(0, min(1, -(ax * dx + ay * dy) / d))
        best = min(best, math.hypot(ax + t * dx, ay + t * dy))
    return best


class UnionFind:
    def __init__(self):
        self.parent = {}

    def find(self, x):
        p = self.parent
        p.setdefault(x, x)
        while p[x] != x:
            p[x] = p[p[x]]
            x = p[x]
        return x

    def union(self, a, b):
        ra, rb = self.find(a), self.find(b)
        if ra != rb:
            self.parent[rb] = ra


def adjacency(segs):
    adj = defaultdict(list)
    for i, s in enumerate(segs):
        adj[s["a"]].append((s["b"], i))
        adj[s["b"]].append((s["a"], i))
    return adj


def components(segs):
    uf = UnionFind()
    for s in segs:
        uf.union(s["a"], s["b"])
    out = defaultdict(list)
    for i, s in enumerate(segs):
        out[uf.find(s["a"])].append(i)
    return sorted(out.values(), key=len, reverse=True)


def shortest(segs, adj, sources, targets, penalty=None):
    """Multi-source Dijkstra. Returns (segment indexes, start node, end node) or None."""
    targets = set(targets)
    dist = {n: 0.0 for n in sources if n in adj}
    heap = [(0.0, i, n) for i, n in enumerate(dist)]
    heapq.heapify(heap)
    prev, tick = {}, len(heap)
    while heap:
        d, _, node = heapq.heappop(heap)
        if d > dist[node]:
            continue
        if node in targets:
            path, cur = [], node
            while cur in prev:
                cur, i = prev[cur]
                path.append(i)
            return path[::-1], cur, node
        for nxt, i in adj[node]:
            nd = d + segs[i]["m"] * (penalty.get(i, 1) if penalty else 1)
            if nd < dist.get(nxt, math.inf):
                dist[nxt], prev[nxt] = nd, (node, i)
                tick += 1
                heapq.heappush(heap, (nd, tick, nxt))
    return None


def alternatives(segs, adj, sources, targets, k=3, min_new=0.3):
    """Up to k paths; each has at least min_new of its length unused by earlier ones."""
    found, penalty = [], {}
    for _ in range(k * 4):
        hit = shortest(segs, adj, sources, targets, penalty)
        if not hit or not hit[0]:
            break
        path = hit[0]
        total = sum(segs[i]["m"] for i in path) or 1
        if all(sum(segs[i]["m"] for i in set(path) - set(o)) / total >= min_new for o in found):
            found.append(path)
            if len(found) == k:
                break
        for i in path:
            penalty[i] = penalty.get(i, 1) * 3
    return found


def disjoint_paths(adj, sources, targets, limit=5):
    """Number of paths sharing no segment (unit-capacity max flow), capped at limit."""
    sources, targets = set(sources), set(targets)
    if sources & targets:
        return None
    flow, count = {}, 0  # segment index -> node the unit of flow leaves from
    while count < limit:
        prev = {s: None for s in sources if s in adj}
        queue, end = deque(prev), None
        while queue and end is None:
            node = queue.popleft()
            for nxt, i in adj[node]:
                if nxt in prev or flow.get(i) == node:
                    continue
                prev[nxt] = (node, i)
                if nxt in targets:
                    end = nxt
                    break
                queue.append(nxt)
        if end is None:
            break
        while prev[end]:
            node, i = prev[end]
            if flow.get(i) == end:
                del flow[i]
            else:
                flow[i] = node
            end = node
        count += 1
    return count
