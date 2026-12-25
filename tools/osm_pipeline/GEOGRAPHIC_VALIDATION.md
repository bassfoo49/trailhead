# Milestone 2B: geographic validation

## Status
**Update 2026-12-24:** the owner reports milestone 2B as a conditional pass (NETWORK_MILESTONES.md). The run report is not yet in the repository. The paragraph below describes the tool when it was delivered.

The reader was checked against `network.py` (schema version 1), and the tests build their databases
with that code. All test data is synthetic; it has **not** been run against the real database.

## Run it
1. Unzip at the repository root, commit, and push to the default branch.
2. Find the run ID: repository → Actions → "Washington OSM download and validation" → open the successful
   run. The number after `/actions/runs/` in the address bar is the ID.
3. Actions → "Washington geographic validation" → Run workflow → paste the ID.
4. Download the `wa-geographic-validation` artifact.

The network artifact is kept for **14 days** from the 2A run, then GitHub deletes it.

### If the workflow cannot fetch it
With the database on your own computer (Python 3.10+, no packages needed), from the repository root:

    gh run download RUN_ID -n wa-trail-network -D network
    python tools/osm_pipeline/geographic/validate_geography.py network/wa-trail-network.sqlite --expected-sha256 073f0222cbda14c8724f8fa7316b1138251e322a7fde0a3ed3d5b024387f29ef

## Exit codes
`0` report written (a disconnected route is a finding, not a failure). `1` hash mismatch or database changed.
`2` database does not match the documented schema: share the error and `geo-report/schema.json`.

## Reports (`geo-report/`)
| File | Contents |
|---|---|
| `geographic_validation.md` | Human summary |
| `geographic_validation.json` | `areas.<id>`: counts, `groups`, `group_links`, `points`, `routes.<id>.<policy>`, `possible_missing_connections`, `unnoded_crossings_on_named_groups`, `geometry_flags`, `build_issues`, `barrier_and_access_nodes`; `way_tag_search`; `connector_candidates` (statewide counts); `statewide_names`; `external_notes` |
| `areas/<id>_segments.csv`, `_junctions.csv`, `.geojson` | Every segment and junction in the test box |
| `schema.json` | Tables, row counts and two sample rows each |

Route policies: `geometric` (everything), `without_prohibited`, `without_prohibited_or_restricted`,
`named_only` (if this fails while `geometric` succeeds, unnamed connectors are needed).
Unknown access is kept in all of them and reported as km; unknown does not mean permitted.

## Performance
No spatial index is needed: one streaming pass serves all areas, and the database is opened
`mode=ro&immutable=1`. Run time and memory on the real 607 MB file are not yet measured; the report
records scan time. Statewide connectivity is held in memory, so memory grows with node count.

## Limitations
- Boxes and seed points in `areas.json` are approximate. Check the matched names before trusting a route.
- Barriers are listed, not applied to route policies.
- A trail with no `name`/`ref` will not match its group.
- Paths leaving a box are not followed. One-way, elevation and conditional access are ignored.
- `connector_candidate` holds no node ids or geometry, so excluded-road links cannot be located in a test
  area. Gaps caused by excluded roads remain unconfirmed.
- OSM geometry does not establish safety, legal access, opening status or maintenance.
