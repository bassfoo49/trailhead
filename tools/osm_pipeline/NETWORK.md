# Washington trail network (Milestone 2A)

Output: `wa-trail-network.sqlite`, separate from the app's trail catalog and Room database.
SQLite was chosen because it is a single compact file, streams to disk during extraction,
can be queried for checks, and converts easily to an indexed Android database later.

Data (c) OpenStreetMap contributors, ODbL 1.0; extract by Geofabrik.

## Apply

Unzip at the repository root. It replaces `.github/workflows/wa-osm-download.yml` and adds
files under `tools/osm_pipeline/`. `validate_pbf.py` and `requirements.txt` are unchanged.

    unzip -o trailhead-milestone-2a.zip -d /path/to/Trailhead
    git add .github/workflows/wa-osm-download.yml tools/osm_pipeline
    git commit -m "Add Washington trail network extraction (2A)"
    git push

Do not commit `data/`, `out/` or `report/`.

## Run

GitHub > Actions > "Washington OSM download and validation" > Run workflow.
The workflow must be on the default branch for the button to appear.

- `snapshot_url` defaults to the validated 2026-12-22 file and checks its SHA-256.
  Geofabrik may not keep dated files; if it is gone, enter `latest`. Keep a copy of any PBF
  you need to reproduce exactly.
- Artifacts: `wa-trail-network` (database, only on success, kept 14 days) and
  `wa-osm-validation` (`validation.*` and `network.*` reports).

Locally: `pip install -r tools/osm_pipeline/requirements-dev.txt`, then
`python -m pytest tools/osm_pipeline/tests`, `validate_pbf.py`, `build_network.py`
(arguments as in the workflow). `validate_network.py FILE.sqlite` rechecks a database.

## Inclusion rules (`rules.py`, first match wins)

Only ways with a `highway` tag are considered.

| highway | Retained when |
|---|---|
| proposed, planned, construction, abandoned, disused, razed, demolished | never |
| footway, path, track, pedestrian, steps, bridleway, cycleway, corridor | always |
| service | always, except `service=parking_aisle/driveway/drive-through` without a positive `foot` |
| unclassified, road | forest ref/name, unpaved surface, `tracktype`, or positive `foot` |
| residential, living_street | forest ref/name, or `foot=designated` |
| tertiary, secondary | forest ref/name and unpaved surface |
| unclassified, road, residential | otherwise: resource road number, with no surface tag or an unpaved one |
| anything else | never |

Positive `foot`: yes, designated, permissive, official. Forest ref/name: `NF`, `FR`, `FS`,
`USFS` followed by a number, or "Forest (Service) Road/Route".

A resource road number is a whole `name` or `ref` value of one or two letters, four digits and
an optional letter (`CG1500A`, `B-1000 Road`), excluding the prefixes SR, US, CR, NE, NW, SE, SW.
These ways have `include_rule = road:resource_number` so they can be audited. The match says
nothing about access, which still comes only from `foot`/`access`.

Retention means **potentially walkable geometry**, not a permitted or safe hiking route.
Private and `foot=no` ways are retained and labelled.

`access_status` comes from `foot`, else `access`: `allowed`, `discouraged`, `restricted`,
`prohibited` or `unknown` (no tag or unrecognised). `access_tag` records which tag decided it.
The highway class never implies permission. `has_conditional=1` means a
`foot:conditional` / `access:conditional` rule exists and is **not** evaluated.
`foot_oneway` comes only from `oneway:foot`.

## Lifecycle-tagged ways

Ways whose only road tag is prefixed (`disused:highway`, `abandoned:highway` and similar) are
**excluded**. They are never read, so they do not appear in `excluded_highway_ways` or
`connector_candidate`. This differs from `highway=path` with `disused=yes` or
`abandoned=yes`, which is retained with the `lifecycle` column set. Values such as
`highway=abandoned` or `highway=disused` are excluded and counted.

To evaluate prefixed ways later, extract them into a separate review list, not into `segment`.
Check each for current evidence (land manager status, access tags, recent imagery or field
observation). Admit one only when that evidence shows it is usable, normally by correcting the
OSM data. Being in OSM, or being able to close a gap, is not evidence that a way is walkable
or permitted.

## Milestone 2B: CG1500A verification

The recovered Milestone 2B geographic validation report identifies
CG1500A near Three Corner Rock as OSM way `518437052`.

Recorded OSM tags:

- `highway=track`
- `ref=CG1500A`
- `tracktype=grade5`

The way was retained in the statewide network under inclusion rule
`core:track`.

The report does not identify an explicit pedestrian access tag.
Therefore, hiking permission remains unknown.

This resolves the earlier question about whether CG1500A was retained
by the extraction pipeline. It does not establish that the road is
currently open, maintained, safe, or legally accessible.

Source: Source: [Milestone 2B geographic validation](../../docs/reports/milestone-2b-geographic-validation.md).

## Topology

- A way is cut at its ends and at every node used more than once by retained ways
  (including itself). Excluded roads never cut or connect anything.
- Crossings without a shared node are not joined.
- Consecutive repeated node refs are collapsed. A closed way with no junction is one segment
  with `from_node = to_node`. Its closing node always remains a segment end.
- A missing node location ends the segment; the gap is not bridged.
- A piece with no spatial extent is not emitted and is reported (`zero_length_piece`). This
  can leave a small gap, which is preferred to inventing a connection.
- Parallel and overlapping ways are all kept.

## Schema (version 1)

| Table | Columns and meaning |
|---|---|
| `meta` | source URL, source SHA-256, replication time, library, schema and rules versions |
| `way` | `way_id`, `include_rule`, `tags` (all tags, JSON), `refs_sha256` (node list after collapsing repeats), `complete` |
| `node` | segment ends and barrier/access nodes: `node_id`, `lat_e7`, `lon_e7`, `degree` (segment ends here; 0 = mid-segment), `tags` (only for barrier/access/foot/ford/locked nodes) |
| `segment` | `segment_id` (`way:seq`), `way_id`, `seq`, `from_node`, `to_node`, `from_index`, `to_index` (positions in the source node list), `length_m`, `is_loop`, `node_ids`, `coords`, common tags, `access_status`, `access_tag`, `foot_oneway`, `has_conditional`, `lifecycle`, `component_id` |
| `issue` | `kind`, `way_id`, `node_id`, `detail` |
| `connector_candidate` | excluded highway ways touching the network at 2+ nodes: possible missing links |

Indexes: `segment_way` (`way_id`, `seq`), `segment_from`, `segment_to`, `segment_component`. There is no geographic index.

`node_ids`: little-endian int64 array. `coords`: little-endian int32 `lat_e7, lon_e7` pairs.
Both are in OSM way order. A way is rebuilt by joining its segments in `seq` order.
Segment IDs are deterministic for the same input and pipeline, and **not stable** across OSM
edits. A saved hike must store its own geometry and direction.

Identical input, code and library versions give the same content; byte equality also assumes
the same SQLite version. Timings are kept in the report, not the database.

## Planned use by the app (approved design, not built)

Milestone 3A, see [ARCHITECTURE.md](../../ARCHITECTURE.md) section 6.2. `build_network.py` and schema version 1 do none of this yet.

- Each state gets one self-contained routing database with an integrated SQLite R-tree (Decision 4).
- The app uses it for planning; the trail catalog stays separate and is used for discovery (Decision 5).
- Segment selection connects only through shared nodes (Decision 6). `component_id` is not adjacency.

- Approved supplemental connectors go in a separate table in the same runtime database, individually reviewed; the validated database is not modified (Decision 7). The 2C scripts still write a separate `connector.sqlite`.

- The runtime database is prepared and validated on a computer and imported manually on the phone, with size, SHA-256, compatibility and spatial-query checks (Decision 8). No script produces a manifest or runtime database yet.
- A planned route may use part of a segment (Decision 9); the database is not split or changed for this.
- `prohibited` segments can be added only through an explicit override (Decision 10); access values are not rewritten.

Open: connector review criteria and table fields; mid-segment joins; prohibited-access warning and marking details; trim and provenance representation; manifest format; storage margin; performance thresholds; R-tree support on the phone and a stable integer key for it.

## Reports and failure

`network.json` / `network.md`: `status`, `source`, `extraction` (retained ways by rule,
excluded highway ways by reason), `network` (segments, junctions, dead ends, length, access,
components, issues by kind, connector candidates), `errors` (failed checks with examples),
`database_bytes`, `database_sha256`, timings, `peak_memory_mib`.

The build fails, and publishes no database, if the source did not pass validation, the SHA-256
differs, or a structural check fails: SQLite integrity, duplicate IDs, missing way or endpoint
node, bad geometry, zero length, endpoint/coordinate/degree mismatch, unsplit junction, a
complete way that cannot be rebuilt, or an empty network. Issues are warnings.

**PASS means internally consistent, not geographically correct.**

`components_without_restricted_or_prohibited` ignores those segments only; it keeps
`unknown` access and does not consider barriers.

## Known limitations

- Milestone 2B performed geographic validation with a conditional pass. Tested areas revealed missing junctions and potential near-misses; crossing detection, access, direction and statewide completeness remain limited. Geographic connectivity does not establish legal access or safety.
- Unbridged or unsplit crossings that lack a shared node in OSM are neither joined nor detected.
- Pedestrian areas are kept only as tagged closed ways; multipolygon areas are not read, and
  nobody can cut across an area.
- Ferries, piers without `highway`, and `via_ferrata` are excluded.
- Sidewalks or shoulders tagged only on an excluded road are missing; check
  `connector_candidate`. It cannot find links that need a chain of excluded roads.
- Paved or untagged forest and rural roads without a forest ref may be excluded.
- Hiking route relations and turn restrictions are not read.
- Barriers are recorded but do not split segments or change access. A barrier node that is
  not a segment end has to be matched through `node_ids`.
- The statewide run is unmeasured. If memory runs out, switch `flex_mem` in `osm_source.py`
  to a file-backed location index, or use a larger runner.
- Artifact storage is limited, especially on private repositories; reduce `retention-days`
  or delete old artifacts if uploads fail.
