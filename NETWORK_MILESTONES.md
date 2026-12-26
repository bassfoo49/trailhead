# Trailhead: Washington Network Milestones

Written 2026-12-24. Sources: the recovered Milestone 1 and 2B reports in `docs/reports/`, NETWORK.md, GEOGRAPHIC_VALIDATION.md, the 2C README, `stevens_pass.json`, and the owner's brief and notes. **The original Milestone 2A extraction report has not been recovered.** The Milestone 2C technical report is preserved in `docs/reports/milestone-2c-stevens-pass.md`; original automated test output has not been independently reviewed in this documentation recovery. Results without a report are marked **[reported]**, meaning not independently verified. Extraction rules and schema are in [NETWORK.md](tools/osm_pipeline/NETWORK.md).

## Milestone 1: OSM download and validation (complete)
**Reports:** [milestone-1-pbf-validation.md](docs/reports/milestone-1-pbf-validation.md) and [.json](docs/reports/milestone-1-pbf-validation.json).

PASS, checked 2026-12-23T19:11:13+00:00 with pyosmium 4.4.0. `washington-261222.osm.pbf`, 367,671,655 bytes; MD5 matched the expected `24f3fd649a13964b337199a5b19824df`; SHA-256 `04238fae2ba9beead035d8aa8d83da3a37d795abcc66208886cfaf92ecaebb71` (same as `stevens_pass.json`); replication time 2026-12-22T21:21:12Z. Counts: 50,168,633 nodes, 5,317,233 ways, 52,442 relations. This validates the source file, not the extracted network.

## Milestone 2A: statewide extraction (complete)
- **Input:** `washington-261222.osm.pbf` (DATASETS.md section 10).
- **Output:** `wa-trail-network.sqlite`, schema 1 (section 11), separate from the app's databases.
- **Construction:** retained `highway` ways are cut at their ends and at every node used more than once; only shared nodes connect.
- **Access:** `allowed`, `discouraged`, `restricted`, `prohibited`, `unknown`, from `foot` then `access`. Conditional rules are flagged, not evaluated.
- **Structural checks:** the build publishes a database only if they pass. Passing means internally consistent, **not** geographically correct.
- **Limitations:** NETWORK.md "Known limitations".
- **Original extraction report (`network.md/json`): not recovered.** The original extraction report has not been recovered. Component counts are preserved below as previously reported figures; original warnings, peak memory measurements, and build timings remain unavailable.
- **Figures [reported, not independently verified]:** database about 607 MB (from GEOGRAPHIC_VALIDATION.md). The 2B report separately records 1,412,949 segments scanned; that is not a substitute for the 2A report.
### Previously reported extraction statistics

The following figures were supplied in the owner's December 24, 2026 project handoff. The original Milestone 2A execution report has not been recovered, so these figures are **previously reported, not independently verified from the original execution report**.

| Measurement | Previously reported result |
|---|---:|
| Extracted segments | 1,412,949 |
| Retained OSM ways | 834,334 |
| Junctions | 560,644 |
| Connected components | 138,040 |
| Dead ends | 522,139 |
| Network geometry | 213,526 km |
| SQLite database size | 606.8 MB |
| Structural validation errors | 0 |

**Database:** `wa-trail-network.sqlite`

**SHA-256:** `073f0222cbda14c8724f8fa7316b1138251e322a7fde0a3ed3d5b024387f29ef`

Structural validation establishes internal database consistency, not geographic accuracy, legal access, or trail safety.

## Milestone 2B: geographic validation (conditional pass)
**Report:** [milestone-2b-geographic-validation.md](docs/reports/milestone-2b-geographic-validation.md). Database SHA-256 `073f0222cbda14c8724f8fa7316b1138251e322a7fde0a3ed3d5b024387f29ef`; 1,412,949 segments scanned in 20.2 s (22.2 s total).

**Verdict [reported by the owner; the report itself states none]:** conditional pass. Good for local exploration, long-distance connectivity incomplete, no statewide rebuild justified.

**What the findings mean:** they describe mapped OSM geometry and tags. "Connected" does **not** mean safe, legal, open or maintained, and `unknown` access is not permission.

**Method:** test boxes and seed points, route policies `geometric`, `without_prohibited`, `without_prohibited_or_restricted`, `named_only`.

### Three Corner Rock / Rock Creek Pass
95 segments, 6 components in the box. Access: 81 unknown, 13 allowed, 1 prohibited.

- **Owner's actual hike:** Rock Creek Pass parking, south on the Pacific Crest Trail, west on Three Corner Rock - North, then forest road CG1500A to the summit. There is no "Rock Creek Pass Trail".
- **Route test `hiked_route`:** connected under all four policies, 3.116 km (2.891 allowed, 0.225 unknown): PCT 2,209 m, Three Corner Rock Trail-North 547 m, CG1500A 225 m, Trail-North 136 m. It starts at the PCT / CG-2090 shared node, not a surveyed parking point, and ends at a node 49 m from the summit seed point.
- **CG1500A:** way 518437052, `highway=track`, `ref=CG1500A`, `tracktype=grade5`, retained as `core:track`, no access tag.
- One segment in the North trail group is tagged `access=no`; the route stays connected without prohibited segments.
- The report lists other geometric paths. The older approach on the other side is, as the owner understands it, no longer maintained or open.
- Dated external note (2026-12-23): DNR listed the western Three Corner Rock Trailhead as temporarily closed. That is not the Rock Creek Pass start.

### Lacamas Creek / Round Lake
2,299 segments, 123.66 km, 213 components in the box. Access: 2,151 unknown, 86 restricted, 60 allowed, 2 prohibited.

- **Route test `south_to_round_lake`:** connected under all four policies, 1.893 km (1.646 unknown, 0.248 allowed), 136 m unnamed. `named_only`: 2.016 km (1.883 unknown, 0.133 allowed).
- McEnry Bridge shares a node with Lacamas Creek Trail. It comes within 2.7 m of Lacamas Park Trails without sharing a node, though the two connect through other segments.
- 112 possible missing connections (dead ends within 30 m of another component; candidates, not confirmed gaps) and 1 unnoded crossing on named groups.
- **Caution (external, checked 2026-12-23):** Clark County reported a trail bridge removed in August 2026, not to be used until reopened (expected January). The page does not say which bridge, so the tested route may not be usable.

### Dog Mountain
31 segments, 8 components in the box. Access: 29 unknown, 1 allowed, 1 restricted. Dog Mountain Trail and the Augspurger group share two nodes; every segment in both groups has unknown access. No possible missing connections. No route test is in the report.

### Lake Serene
220 segments, 13 components in the box. Access: 134 allowed, 64 unknown, 22 restricted. The Lake Serene group (which includes two same-named roads) shares a node with Bridal Veil Falls Trail; 95 of its 102 segments are `foot=designated`, 7 unknown. All 21 Bridal Veil segments are `foot=designated`. Three possible missing connections, on Cable Drop / Mount Index River Road and unnamed service roads. No route test is in the report.

### Statewide and connector candidates
- Pacific Crest Trail by name: 617 segments, 804.23 km, **2 components** (largest 502.98 km).
- 118,070 excluded-road connector candidates statewide. They cannot be assigned to an area or used to explain a gap.

### Stevens Pass PCT
**Not one of this report's test areas.** The 168 m break between nodes 1013210510 and 1021896244 is [reported]. The two statewide PCT components are consistent with one break but the report does not locate it.

**Diagnostic limits:** route tests use only segments inside each box; direction, one-way rules, elevation and condition are ignored; excluded-road locations are not stored; maintenance status is not derived.

## Milestone 2C: Stevens Pass connector (proof of concept passed)
**Cause:** the linking way is a parking aisle, which the rules drop unless it has a positive `foot` tag.

| Item | Value |
|---|---|
| Connector | OSM way 1030598406 (access **unknown**) |
| Split | Node 9499973902, where footway 1030598403 meets it |
| Route ends | Nodes 1013210510 to 1021896244 |
| Bridge way (`bridge_way`) | 167552492 |
| Components expected | 29464754 and 36769500 |
| Source PBF SHA-256 | `04238fae2ba9beead035d8aa8d83da3a37d795abcc66208886cfaf92ecaebb71` |
| Database SHA-256 | `073f0222cbda14c8724f8fa7316b1138251e322a7fde0a3ed3d5b024387f29ef` |

**Design:** the connector is in its own database; the main database is opened read-only and the two are combined in memory. A connector node in the middle of a main segment raises an error instead of being silently missed. US 2 is not part of the route. Outputs: `out/connector.sqlite`, `report.md`, `route.geojson`.

**Results [reported]:** six automated tests pass; the original database is unchanged; statewide validation was run (**its figures are not supplied**).

**Limits:** one hand-picked example. No connector discovery, general routing or app integration. Shared nodes show that ways meet, not permission, safety, bridge condition or seasonal access. It does **not** show statewide connector readiness.

## Read-only inspection of the statewide database [reported]
Added 2026-12-25. The owner ran `sqlite3` with `mode=ro&immutable=1` on the real database; the output was not rerun for this document. SHA-256 was `073f0222cbda14c8724f8fa7316b1138251e322a7fde0a3ed3d5b024387f29ef` before and after.

- `meta`: schema_version 1, rules_version 2, pyosmium 4.4.0, replication 2026-12-22T21:21:12Z, source SHA-256 as in Milestone 1.
- Indexes: `segment_component`, `segment_to`, `segment_from`, `segment_way`, `sqlite_autoindex_segment_1`. No geographic index.

## Milestone 3A: architecture (design only, in progress)
Added 2026-12-25. No code, database or script has changed. The completed records above are unaffected. Details: [ARCHITECTURE.md](ARCHITECTURE.md) section 6.2.

| Decision | Status |
|---|---|
| 4: integrated R-tree; one self-contained routing database per state | Approved, not built |
| 5: catalog v2.2 for discovery; Trails map replaces the context sketch; network for planning | Approved, not built |
| 6: connection-aware segment selection | Approved, not built |
| 7: connectors in a separate table inside each state's runtime database | Approved, not built |
| 8: manual, versioned database installation with temporary rollback | Approved, not built |
| 9: routes may start, end or turn around partway along a segment | Approved, not built |
| 10: explicit override for prohibited access, primary and connector segments | Approved, not built |
| 11: watch warning and marking of prohibited portions | Deferred for current scope |
| 12: routes needing unsupported watch features are not sent | Deferred for current scope |
| Watch scope: no planned-route breadcrumb; recorded track and estimated progress | Approved, not built |
| 14: planned distance sent once to the watch | Approved, not built |

Unresolved: connector review and verification criteria, prohibited-access warning and marking details, mid-segment joins, trim and provenance representation, manifest format and storage margin, R-tree support on Android, interruption and restart tests, performance thresholds.

Adding an R-tree will change the database's SHA-256. The hash above stays the record of the database that Milestones 2A to 2C used; an indexed database needs its own recorded hash and checks.
