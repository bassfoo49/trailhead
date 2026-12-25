# Trailhead: Washington Network Milestones

Written 2026-12-24. Sources: NETWORK.md, GEOGRAPHIC_VALIDATION.md, the 2C README, `stevens_pass.json`, and the owner's brief and notes. **No run report or test output was supplied**, so results are marked **[reported]** and missing detail is listed, not filled in. Extraction rules and schema are in [NETWORK.md](NETWORK.md) and are not repeated.

## Milestone 1: OSM download and validation
Complete [reported]. `validate_pbf.py` and the download workflow.

## Milestone 2A: statewide extraction (complete)
- **Input:** `washington-261222.osm.pbf` (DATASETS.md section 10).
- **Output:** `wa-trail-network.sqlite`, schema 1 (section 11), separate from the app's databases.
- **Construction:** retained `highway` ways are cut at their ends and at every node used more than once; only shared nodes connect.
- **Access:** `allowed`, `discouraged`, `restricted`, `prohibited`, `unknown`, from `foot` then `access`. Conditional rules are flagged, not evaluated.
- **Structural checks:** the build publishes a database only if they pass. Passing means internally consistent, **not** geographically correct.
- **Limitations:** NETWORK.md "Known limitations".
- **Not supplied:** `network.md/json` and `validation.*` (counts, components, warnings, size, timings, memory).

## Milestone 2B: geographic validation (conditional pass)
**Method:** test boxes and seed points (`areas.json`), one read-only pass, route policies `geometric`, `without_prohibited`, `without_prohibited_or_restricted`, `named_only`; reports of possible missing links, unnoded crossings and geometry flags.

**Verdict [reported]:** good for local exploration; long-distance connectivity incomplete; no statewide rebuild justified.

**Diagnostic limits:** boxes are approximate; barriers are not applied; unnamed trails do not match a named group; paths leaving a box are not followed; one-way, elevation and conditional access are ignored; gaps from excluded roads cannot be located from `connector_candidate`.

| Area | What the kit can say |
|---|---|
| Three Corner Rock | **Owner's actual hike:** Rock Creek Pass parking, south on the Pacific Crest Trail, west on Three Corner Rock - North, then forest road CG1500A to the summit. The older approach on the other side is, as the owner understands it, no longer maintained or open. There is no "Rock Creek Pass Trail". The 2B result for this route, and CG1500A's tags, are **not supplied** |
| Lacamas Creek / Round Lake | The owner's complex acceptance test. 2B findings **not supplied** |
| Dog Mountain | 2B findings **not supplied** |
| Lake Serene | 2B findings **not supplied**. (The 40 pieces in D-16 are a catalog fact, not a 2B result) |
| Stevens Pass PCT | Disconnected: 168 m break between nodes 1013210510 and 1021896244 |

Nothing here confirms that any route is open, legal, maintained or safe.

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
