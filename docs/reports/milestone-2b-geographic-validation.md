# Geographic validation (Milestone 2B)

- Database SHA-256: `073f0222cbda14c8724f8fa7316b1138251e322a7fde0a3ed3d5b024387f29ef`
- Segments scanned: 1,412,949; scan 20.2 s, total 22.2 s
- Findings describe mapped OSM geometry and tags only. They do not show that a route is safe, legal, open or maintained.

## Lacamas Creek / Round Lake

2299 segments, 123.66 km, 213 components in box, 836 junctions, 741 dead ends, cycle rank 340.
Access (segments): {'unknown': 2151, 'restricted': 86, 'allowed': 60, 'prohibited': 2}

| Group | Segments | km | Ways | Names | Access |
|---|---|---|---|---|---|
| lacamas_creek | 7 | 0.998 | 107455647, 107455660, 107455675 | Lacamas Creek Trail | {'unknown (no tag)': 7} |
| mcenry_bridge | 2 | 0.311 | 107455703, 130098695 | McEnry Bridge; McEnry Trail | {'unknown (no tag)': 2} |
| lake_to_lake | 5 | 0.192 | 107455666, 130098693, 130098694, 130099692 | Lake to Lake Trail | {'unknown (no tag)': 5} |
| lacamas_park | 74 | 6.516 | 107455637, 107455639, 107455677, 107455682, 107455705, 107455720, 109172916, 109174496 ... | Lacamas Park Trails | {'allowed (foot=yes)': 29, 'unknown (no tag)': 44, 'restricted (foot=private)': 1} |
| round_lake | 18 | 1.807 | 107455644, 107455668, 107455699, 107455709, 130098696, 130099693, 1353731128 | Round Lake Loop | {'allowed (foot=yes)': 7, 'unknown (no tag)': 11} |

- lacamas_creek / mcenry_bridge: shared node at [45.597106, -122.39474]
- lacamas_creek / lake_to_lake: no shared node (nearest 23.2 m; connected via other segments: True)
- lacamas_creek / lacamas_park: no shared node (nearest 27.2 m; connected via other segments: True)
- lacamas_creek / round_lake: no shared node (nearest 525.3 m; connected via other segments: True)
- mcenry_bridge / lake_to_lake: shared node at [45.597223, -122.394493], [45.597255, -122.394426]
- mcenry_bridge / lacamas_park: no shared node (nearest 2.7 m; connected via other segments: True)
- mcenry_bridge / round_lake: no shared node (nearest 526.9 m; connected via other segments: True)
- lake_to_lake / lacamas_park: shared node at [45.597095, -122.393189], [45.597273, -122.394391], [45.59652, -122.391603]
- lake_to_lake / round_lake: shared node at [45.600902, -122.404595], [45.600523, -122.403893], [45.601067, -122.404504], [45.600605, -122.40413]
- lacamas_park / round_lake: shared node at [45.603285, -122.405773], [45.600164, -122.400182], [45.600653, -122.399231], [45.599653, -122.402973]

### Route test: south_to_round_lake

- **geometric**: connected, 1.893 km, access km {'unknown': 1.646, 'allowed': 0.248}, unnamed 136 m, barrier/access nodes 0, conditional ways [], lifecycle ways []
- **without_prohibited**: connected, 1.893 km, access km {'unknown': 1.646, 'allowed': 0.248}, unnamed 136 m, barrier/access nodes 0, conditional ways [], lifecycle ways []
- **without_prohibited_or_restricted**: connected, 1.893 km, access km {'unknown': 1.646, 'allowed': 0.248}, unnamed 136 m, barrier/access nodes 0, conditional ways [], lifecycle ways []
- **named_only**: connected, 2.016 km, access km {'unknown': 1.883, 'allowed': 0.133}, unnamed 0 m, barrier/access nodes 0, conditional ways [], lifecycle ways []

Waypoints used: southernmost node of lacamas_creek; any node of round_lake

Shortest geometric path: Lacamas Creek Trail (998 m) → McEnry Bridge (23 m) → Lake to Lake Trail (10 m) → Lacamas Park Trails (479 m) → (unnamed path) (136 m) → Lacamas Park Trails (248 m)

Segment-disjoint paths (max 5): 1. Segments whose loss disconnects the route: 1.
  1. 1.893 km via Lacamas Creek Trail, McEnry Bridge, Lake to Lake Trail, Lacamas Park Trails, (unnamed path)
  2. 2.53 km via Lacamas Creek Trail, (unnamed footway), (unnamed service), Lacamas Park Trails
  3. 2.176 km via Lacamas Creek Trail, (unnamed path), (unnamed footway), McEnry Bridge, Lake to Lake Trail, Lacamas Park Trails, Clothesline, Woodburn Falls Trail

Possible missing connections (dead end within 30 m of another component): 112
- 1.8 m at [45.623645, -122.407099]: way 739545079 (unnamed service) → way 864979824 (unnamed service) (unknown)
- 1.8 m at [45.623645, -122.407076]: way 864979824 (unnamed service) → way 739545079 (unnamed service) (restricted)
- 3.1 m at [45.587769, -122.403352]: way 1593182878 (unnamed footway) → way 1447749235 (unnamed footway) (unknown)
- 3.8 m at [45.612333, -122.399566]: way 800408476 (unnamed footway) → way 800408480 (unnamed footway) (unknown)
- 3.8 m at [45.612326, -122.399519]: way 800408480 (unnamed footway) → way 800408476 (unnamed footway) (unknown)
- 4.9 m at [45.623489, -122.398598]: way 864967458 (unnamed service) → way 755784173 (unnamed service) (unknown)
- 5.1 m at [45.604312, -122.376772]: way 1231261839 (unnamed footway) → way 1237161392 (unnamed service) (unknown)
- 5.2 m at [45.604359, -122.37615]: way 1237161393 (unnamed service) → way 1231261839 (unnamed footway) (unknown)
Barrier/access nodes: 65; build issues: {'self_touching_way': 12, 'area_perimeter_only': 1, 'junction_across_layers': 1}
Unnoded crossings on named groups: 1
Geometry flags: {'duplicate_geometry': 0, 'self_loops': 10, 'under_1m': 21, 'vertex_jump_over_500m': []}

> Outside the network (checked 2026-12-23): Clark County reports a trail bridge removed in August 2026 and not to be used until reopened (expected January). The page does not say which bridge. Mapped connectivity across it may not be usable. https://clark.wa.gov/public-works/lacamas-regional-park

## Rock Creek Pass / Three Corner Rock

95 segments, 112.75 km, 6 components in box, 56 junctions, 21 dead ends, cycle rank 11.
Access (segments): {'unknown': 81, 'allowed': 13, 'prohibited': 1}

| Group | Segments | km | Ways | Names | Access |
|---|---|---|---|---|---|
| pct | 10 | 21.239 | 150731749, 1040908424 | Pacific Crest Trail | {'allowed (foot=yes)': 10} |
| tcr_north | 4 | 13.391 | 518461475, 518461476, 518461477, 1062517251 | Three Corner Rock Trail; Three Corner Rock Trail-North | {'prohibited (access=no)': 1, 'allowed (foot=designated)': 2, 'unknown (no tag)': 1} |
| cg1500a | 4 | 1.589 | 518437052 | CG1500A | {'unknown (no tag)': 4} |
| cg2090 | 4 | 3.286 | 6110468 | CG-2090 Road | {'unknown (no tag)': 4} |
| cg2000 | 9 | 6.495 | 150731774, 150731784, 518258190 | CG-2000 Road | {'unknown (no tag)': 9} |

- pct / cg2090: shared node at [45.749118, -122.043149]
- pct / tcr_north: shared node at [45.736324, -122.043144]
- tcr_north / cg1500a: shared node at [45.732669, -122.045992], [45.731812, -122.048441]
- summit seed point: 6.2 m from way 518461476 (Three Corner Rock Trail-North, access allowed)

### Route test: hiked_route

- **geometric**: connected, 3.116 km, access km {'allowed': 2.891, 'unknown': 0.225}, unnamed 0 m, barrier/access nodes 0, conditional ways [], lifecycle ways []
- **without_prohibited**: connected, 3.116 km, access km {'allowed': 2.891, 'unknown': 0.225}, unnamed 0 m, barrier/access nodes 0, conditional ways [], lifecycle ways []
- **without_prohibited_or_restricted**: connected, 3.116 km, access km {'allowed': 2.891, 'unknown': 0.225}, unnamed 0 m, barrier/access nodes 0, conditional ways [], lifecycle ways []
- **named_only**: connected, 3.116 km, access km {'allowed': 2.891, 'unknown': 0.225}, unnamed 0 m, barrier/access nodes 0, conditional ways [], lifecycle ways []

Waypoints used: shared node(s) of pct and cg2090; shared node(s) of pct and tcr_north; shared node(s) of tcr_north and cg1500a; node 49 m from seed point

Shortest geometric path: Pacific Crest Trail (2209 m) → Three Corner Rock Trail-North (547 m) → CG1500A (225 m) → Three Corner Rock Trail-North (136 m)

### Route test: any_path_to_summit

- **geometric**: connected, 3.116 km, access km {'allowed': 2.891, 'unknown': 0.225}, unnamed 0 m, barrier/access nodes 0, conditional ways [], lifecycle ways []
- **without_prohibited**: connected, 3.116 km, access km {'allowed': 2.891, 'unknown': 0.225}, unnamed 0 m, barrier/access nodes 0, conditional ways [], lifecycle ways []
- **without_prohibited_or_restricted**: connected, 3.116 km, access km {'allowed': 2.891, 'unknown': 0.225}, unnamed 0 m, barrier/access nodes 0, conditional ways [], lifecycle ways []
- **named_only**: connected, 3.116 km, access km {'allowed': 2.891, 'unknown': 0.225}, unnamed 0 m, barrier/access nodes 0, conditional ways [], lifecycle ways []

Waypoints used: shared node(s) of pct and cg2090; node 49 m from seed point

Shortest geometric path: Pacific Crest Trail (2209 m) → Three Corner Rock Trail-North (547 m) → CG1500A (225 m) → Three Corner Rock Trail-North (136 m)

Segment-disjoint paths (max 5): 1. Segments whose loss disconnects the route: 1.
  1. 3.116 km via Pacific Crest Trail, Three Corner Rock Trail-North, CG1500A
  2. 7.441 km via CG-2090 Road, W-1490 Road, Three Corner Rock Trail, Three Corner Rock Trail-North
  3. 5.155 km via Pacific Crest Trail, (unnamed track), CG1500A, Three Corner Rock Trail-North

Possible missing connections (dead end within 30 m of another component): 0
Barrier/access nodes: 13; build issues: {}
Unnoded crossings on named groups: 0
Geometry flags: {'duplicate_geometry': 0, 'self_loops': 0, 'under_1m': 0, 'vertex_jump_over_500m': []}

> Outside the network (checked 2026-12-23): DNR lists the Three Corner Rock Trailhead in Yacolt Burn State Forest (western approach) as temporarily closed for forest management. This is not the Rock Creek Pass start. https://dnr.wa.gov/Yacolt
> Outside the network (checked 2026-12-23): Published coordinates for the PCT road crossing disagree by several km, so the start is taken from the PCT / CG2090 shared node, not from a point. https://www.wta.org/go-hiking/hikes/three-corner-rock

## Dog Mountain

31 segments, 22.57 km, 8 components in box, 15 junctions, 18 dead ends, cycle rank 5.
Access (segments): {'unknown': 29, 'allowed': 1, 'restricted': 1}

| Group | Segments | km | Ways | Names | Access |
|---|---|---|---|---|---|
| dog_mountain | 9 | 6.729 | 36050316, 541747523, 1315885378, 1315885379 | Dog Mountain Trail | {'unknown (no tag)': 9} |
| augspurger | 5 | 7.759 | 36418324, 281464968, 541749595 | Augspurger Trail; Dog-Augspurger Tie Trail | {'unknown (no tag)': 5} |

- dog_mountain / augspurger: shared node at [45.699351, -121.708121], [45.716477, -121.702356]

Possible missing connections (dead end within 30 m of another component): 0
Barrier/access nodes: 0; build issues: {}
Unnoded crossings on named groups: 0
Geometry flags: {'duplicate_geometry': 0, 'self_loops': 0, 'under_1m': 0, 'vertex_jump_over_500m': []}


## Lake Serene

220 segments, 36.07 km, 13 components in box, 50 junctions, 52 dead ends, cycle rank 9.
Access (segments): {'unknown': 64, 'restricted': 22, 'allowed': 134}

| Group | Segments | km | Ways | Names | Access |
|---|---|---|---|---|---|
| lake_serene | 102 | 6.971 | 6141599, 33724723, 33724724, 33724734, 35565745, 35649240, 35649242, 145298202 ... | Lake Serene Road; Lake Serene Trail; Lake Serene Trailhead Road | {'unknown (no tag)': 7, 'allowed (foot=designated)': 95} |
| bridal_veil | 21 | 0.578 | 33724737, 1569080774, 1569080775, 1569080776, 1569080777, 1569080778, 1569080779, 1569080780 ... | Bridal Veil Falls Trail | {'allowed (foot=designated)': 21} |

- lake_serene / bridal_veil: shared node at [47.792885, -121.570611]

Possible missing connections (dead end within 30 m of another component): 3
- 12.4 m at [47.808974, -121.571779]: way 815090845 Cable Drop → way 6140010 Mount Index River Road (unknown)
- 29.1 m at [47.805552, -121.548414]: way 242107529 (unnamed service) → way 242110647 (unnamed service) (restricted)
- 29.1 m at [47.80575, -121.548159]: way 242110647 (unnamed service) → way 242107529 (unnamed service) (unknown)
Barrier/access nodes: 39; build issues: {'self_touching_way': 1}
Unnoded crossings on named groups: 0
Geometry flags: {'duplicate_geometry': 0, 'self_loops': 1, 'under_1m': 6, 'vertex_jump_over_500m': []}


## Way tag search: CG1500A

- way 518218960 (core:track): `{"highway": "track", "name": "CG-1500 Road", "ref": "CG1500", "tracktype": "grade3"}`
- way 518437052 (core:track): `{"highway": "track", "ref": "CG1500A", "tracktype": "grade5"}`

## Excluded-road connector candidates

118,070 statewide. **They cannot be assigned to a test area or used to explain a gap:** the database stores no node ids or geometry for them.

- residential (highway:residential): 44,841 ways
- service (service:minor): 37,109 ways
- tertiary (highway:tertiary): 14,613 ways
- secondary (highway:secondary): 8,477 ways
- unclassified (highway:unclassified): 6,405 ways
- primary (highway:primary): 4,936 ways
- trunk (highway:trunk): 954 ways
- living_street (highway:living_street): 144 ways
- primary_link (highway:primary_link): 134 ways
- secondary_link (highway:secondary_link): 76 ways

## Statewide same-name checks

| Key | Segments | km | Components | Largest km |
|---|---|---|---|---|
| pct | 617 | 804.23 | 2 | 502.98 |
| lake_trail | 23 | 4.17 | 4 | 2.4 |
| loop_trail | 162 | 24.86 | 15 | 10.7 |
| ridge_trail | 80 | 20.31 | 11 | 7.48 |
| lacamas | 92 | 8.75 | 7 | 7.51 |
| round_lake | 21 | 3.95 | 3 | 1.81 |

## Limits

- Route tests use only segments inside each box; a failure can mean the path leaves the box.
- Direction and foot one-way rules are ignored. Elevation and trail condition are not evaluated.
- Excluded roads are not in route tests and their location is not stored. A gap may be an excluded road, driveway or parking aisle, and cannot be confirmed here.
- Maintenance status is not derived from the network.
