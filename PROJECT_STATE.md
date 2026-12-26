# Trailhead: Project State

**Read this first.** Last updated 2026-12-25. It says where the project is *now*. The reasoning lives in the other documents.

| Read next | For |
|---|---|
| [NETWORK_MILESTONES.md](NETWORK_MILESTONES.md) | The statewide network work: milestones 1 to 2C, evidence and gaps |
| [ARCHITECTURE.md](ARCHITECTURE.md) | Design philosophy: Trails, Hike, Logbook, watch and phone, future routes |
| [DECISIONS.md](DECISIONS.md) | Why things are the way they are |
| [DATASETS.md](DATASETS.md) | Every dataset, its fields, how to regenerate it, its limits |
| [ROADMAP.md](ROADMAP.md) | What is done, current, next, later and deferred |
| [RECOVERY.md](RECOVERY.md) | Rebuilding after a sandbox reset, clone, transfer or long break |
| [docs/TRAIL_IN_CONTEXT_SPEC.md](docs/TRAIL_IN_CONTEXT_SPEC.md) | Detailed spec of the latest milestone |

**Evidence tags:** **[owner]** reported or decided by the owner. **[verified]** checked by Claude in its sandbox (files, data, Python). **[unverified]** not confirmed by a build or a device. **[reported]** given by the owner as a result, but the report or test output behind it has not been supplied to this kit. Claude has no Android SDK, so it has **never compiled or run the app**.

---

## 1. Product vision

A personal hiking system for Washington (Oregon next): a **Wear OS watch** that records the hike and watches for danger, and an **Android phone** where hikes are discovered, followed and reviewed. It must work **offline**, on the trail, with no account and no paid service.

| Tab | Purpose |
|---|---|
| **Trails** | **Discovery and planning:** find trails, explore context, and plan routes (planning is approved, not built). |
| **Hike** | **Following and recording:** use a saved route during a hike; live activity and tracking. |
| **Logbook** | **Completed hikes and personal history** |
| Settings | Preferences and map storage |

The direction in one line: move from **trail discovery** (one record) toward **hike discovery** (trails in relation to each other), then planning, without pretending a catalog record is a hike.

## 2. Current milestone

**Milestone 3A: architecture approved; first implementation slice authorized for a new session (no code changed yet).** Approved [owner]: Decisions 4 (R-tree, one routing database per state), 5 (catalog for discovery, network for planning, a map in Trails), 6 (connection-aware selection), 7 (reviewed connectors in a separate table), 8 (manual, versioned database installation with temporary rollback), 9 (partial segments), 10 (explicit override for prohibited access), the watch scope change, and 14 (planned distance sent once to the watch). Decision 11's watch behavior and Decision 12 are deferred. See [ARCHITECTURE.md](ARCHITECTURE.md) section 6.2.

**Previous work: Washington statewide OSM network (data and Python only; nothing in the app uses it yet).** Details: [NETWORK_MILESTONES.md](NETWORK_MILESTONES.md).

| Milestone | Status | Evidence |
|---|---|---|
| 1: OSM download and validation | Complete (PASS) | `docs/reports/milestone-1-pbf-validation.*` |
| 2A: statewide network extraction | Complete | [reported]; original report not recovered |
| 2B: geographic validation | **Conditional pass**: good for local exploration, long-distance connectivity incomplete, no statewide rebuild justified | Findings: `docs/reports/milestone-2b-geographic-validation.md`. Verdict [reported]; whether to close 2B is undecided |
| 2C: Stevens Pass connector | Technical proof of concept passed (6 tests) | Technical report: `docs/reports/milestone-2c-stevens-pass.md`; six automated tests previously reported. One hand-picked connector, not verified for pedestrian use. |

**Step 1 (targeted fixes), delivery `step1-fixes`, built 2026-12-23.** Hidden connectors (McEnry Bridge), scattered-trail framing (Lake to Lake), trail name in the top bar. No build or phone test result is on record [unverified].

The earlier **Step 2 segment pilot** (two small areas from raw OSM) is superseded by the statewide extraction (D-32 still applies).

Trail In Context was tested on the phone and committed to GitHub [owner].

## 3. Current architecture

```
 Watch (:wear)  <-- Data Layer -->  Phone (:app)
        \                              /
                 Shared (:core), pure Kotlin, unit-tested
```

- **:core** (41 main files): geometry and track maths, GPX, routes, sync contract, catalog logic (classifier, search ranking, CSV readers, page rules, context builder).
- **:app** (60): Compose UI, Room catalog, MapLibre maps, storage, sync listener.
- **:wear** (29): Compose for Wear OS, Health Services exercise, sensors, storm alert, SOS.
- 39 test files, 286 tests in the repository **[verified count]**. Claude has not run them.

**Versions** (pinned in `gradle/libs.versions.toml`): Gradle 9.5.0 (9.6.0 broke the build), AGP 8.13.2, Kotlin 2.2.21, KSP 2.3.0, Compose BOM 2024.09.03, Room 2.8.4 on bundled SQLite 2.6.2, MapLibre 11.5.2, Health Services 1.1.0, play-services-wearable 18.2.0. Phone minSdk 34 / target 34 / compile 36; watch minSdk 30 / target 36. Both apps use applicationId `com.trailhead.hike`.

## 4. Current datasets (summary; full detail in DATASETS.md)

| Shipped file (`app/src/main/assets/catalog/`) | Rows | Content |
|---|---|---|
| `wa-hiking-catalog-v2.2.csv` | 7,543 (7,541 imported) | One record per trail name |
| `wa-hiking-geometry-v2.2.csv` | 7,543 | Each trail's lines, zoom box, cluster count |
| `wa-hiking-links-v2.2.csv` | 7,317 | Junctions: where two trails meet (6,983 pairs) |

Generated by `tools/prepare_trail_geometry.py` from two owner-held exports (**not in the repository**). Regeneration reproduces them byte for byte **[verified 2026-12-22]**.

**Trail ids are NOT stable between exports.** Never join files from different exports.

## 5. Completed features

| Area | Feature | State |
|---|---|---|
| Watch | 4-page HUD (Vitals, Stats, Controls + breadcrumb, SOS), hold-to-end, summary, sunset/sunrise countdown, Health Services recording | [owner] used; the end-hike bug is resolved |
| Watch | Barometric storm alert (gated by GPS altitude) | Tested only by debug trigger [unverified outdoors] |
| Sync | Telemetry, waypoints, finished hike, routes, pause/resume/end | Built; no outdoor test on record |
| Phone | Live Hike tab, Logbook (photos, map, elevation, undo delete), GPX export/share | Built |
| Maps | USGS topo and imagery, offline area download, protected basic US map, offline notice | [owner] confirmed offline works |
| Routes | GPX import and follow | Compiles [owner]; **never tried with a real GPX** |
| Catalog | Offline search: by name (fuzzy), near me, near a place | [owner] works |
| Trails | **Trail Preview** (real lines on the Hike map) | [owner] works, fast |
| Trails | **Trail Detail Page** (facts, notes, Connects to) | [owner] works |
| Trails | **Saved trails** | Built with the page; persistence not explicitly confirmed [unverified] |
| Trails | **Trail In Context** | [owner] tested and committed; weak on dense networks |

## 6. In progress

- Recovery Kit, DECISIONS.md and ROADMAP.md updated for Milestone 3A (this revision), approved by the owner for commit.
- Build and phone test of `step1-fixes`, unless already done.
- First slice authorized for a new session: planned distance to the watch (Decision 14) and watch Screen 3. Everything else in Milestone 3A is approved as design only and needs a go-ahead before coding.

## 7. Major decisions (details in DECISIONS.md)

- Trails = discovery and planning; Hike = following and recording; Logbook = completed hikes and personal history. Trails planning is approved, not implemented.
- A trail is not a hike. Catalog (rebuildable reference data) and Logbook (personal data) never mix.
- No live trail lookups: the catalog is local. Only coordinates come from a geocoder.
- Connections come only from **shared junction points**, never from names or closeness.
- Lines are shown as separate pieces; nothing is stitched or guessed.
- Context is preserved when exploring; opening another page is explicit.
- Add To Hike comes **after** Trail In Context (D-05). Milestone 3A Decisions 5 and 6 move selection to a Plan mode on a Trails map, replacing the context sketch (D-05, D-21 superseded in part). Navigation is later.
- A planned route keeps its own geometry and OSM provenance; disconnected sections are marked with `sectionStarts` (approved, not built).
- Routing uses individual OSM path segments; shared OSM nodes are what connect them (D-34, D-35).
- Supplemental connectors stay a separate layer, and nothing excluded is added automatically (D-36, D-37). Planned: a separate table inside each state's runtime database, each connector reviewed, unverified ones clearly warned (Milestone 3A Decision 7, not built).
- **Not built:** disconnected-segment override, interactive routing, generalized connectors, any Android use of the network.

## 8. Known limitations

**Data**
- A record is **everything with one name**: its length is a network length, not a hike. 512 trails are used in several separate places; 600 (8%) have a search point more than 0.25 mi from their own lines, so "nearby" is wrong for them.
- Same-name merging also leaks connections: the largest linked group holds 45% of all trails. Fixing it (catalog v3) is **not** a prerequisite for current work [owner].
- 23% of trails share no junction with any other. Even the Pacific Crest Trail is five separate clusters.
- Spelling duplicates exist (for example "Lilly Fields Trail" and "Lily Fields Trail").
- Popular hike names are often not the map's names (3 of 33 famous trails not found). No alias table.
- No trailheads, elevation gain, difficulty or destination data. No Oregon.
- The road-hiding classifier's accuracy has not been measured.

**Statewide network**
- Structural PASS means internally consistent, not geographically correct.
- Long-distance connectivity is incomplete. Stevens Pass has a 168 m break in the PCT (nodes 1013210510 and 1021896244); only the separate 2C layer bridges it.
- Unknown access is kept and never means permitted. Barriers are recorded but not applied.
- Artifacts on GitHub Actions expire after 14 days (RECOVERY.md section 9).

**Product**
- No outdoor end-to-end test is on record (battery, GPS under canopy, sync over hours, storm alert).
- Route following has never been exercised with a real route.
- Safety features from the original brief are missing: overdue check-in, emergency contacts, low-battery safe mode.
- Context view: flat (no terrain, no pinch zoom); its nearby search sees only each trail's main cluster.
- Max heart rate fixed at 185; imperial units only; place search needs internet.

**Process**
- Claude cannot compile; expect occasional build errors on new deliveries.
- A Git problem (Gradle's user home inside the project folder) may still be open; the delivered `.gitignore` does not list those folders.
- Source data exports are outside the repository (RECOVERY.md section 2).

## 9. Immediate roadmap

1. Independent backups of both the statewide SQLite database and PBF are confirmed by the owner. Record backup locations and independently verify copied-file hashes when convenient.
2. Verify `step1-fixes` on the phone, if not done.
3. No further design question is required to start the first coding slice (Decision 14 and watch Screen 3); its own open points are listed below.
4. Still open: Decision 14 lifecycle details (a distance never used by a hike, Follow during a hike, a second hike without Follow again), retiring planned-geometry sync to the watch, Screen 3 layout, phone following view and GPX export marking, restricted-access and direction handling, first-segment direction, exact trim and provenance representation, mid-segment joins, connector review, R-tree support on Android, manifest format, storage margin, interruption and restart tests, device and battery testing, and performance benchmarks (ARCHITECTURE.md section 6.2).

## 10. Working agreements

- Do not modify code or datasets, rebuild the network, or start Android map or route-builder work without the owner's approval.
- Claude implements; Copilot gives independent architecture review.
- The owner builds on Windows (PowerShell, Android Studio), project at `...\Desktop\app\trailhead`, with `.\gradlew :core:testDebugUnitTest :app:assembleDebug`.
- Claude delivers zips to unzip over the project root, and says plainly what was not verified. Zips cannot delete files, so deletions need a script.
- The owner likes **discussion and a plan before implementation** for new milestones, focused scope, and honest trade-offs; and watches Claude usage limits.

**Keeping these documents alive:** after each milestone update this file (sections 2, 5, 6, 8, 9), add any decision to DECISIONS.md, and move items in ROADMAP.md.
