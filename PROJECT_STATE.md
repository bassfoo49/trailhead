# Trailhead: Project State

**Read this first.** Last updated 2026-12-30, at `844fa24`. It says where the project is *now*. The reasoning lives in the other documents.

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
| **Trails** | **Discovery and planning:** find trails, explore context, and plan routes on the statewide network. |
| **Hike** | **Following and recording:** use a saved route during a hike; live activity and tracking. |
| **Logbook** | **Completed hikes and personal history** |
| Settings | Preferences and map storage |

The direction in one line: move from **trail discovery** (one record) toward **hike discovery** (trails in relation to each other), then planning, without pretending a catalog record is a hike.

## 2. Current milestone

**Stage 1: watch track durability and full-resolution recording.** The planned code is pushed (`844fa24`). Acceptance testing is not finished.

| Slice | Commit | What it does |
|---|---|---|
| 1A | `4ed988a` | Repeat-safe phone import, receipts that keep deleted hikes deleted, GPX split at gaps, retry of waiting hikes |
| 1B | `fec72a0` | Every delivered GPS sample used with its own time, about 5 s apart |
| 1C | `1379581` | Checksummed journal format, replay rules, package builder in `:core` |
| 1D | `27da12e` | Watch journals each hike and builds the full-resolution package from it |
| 1E | `1318dab` | Watch outbox, verified transfer, phone acknowledgment, one backup copy |
| 1F | `ac0586a`, `844fa24` | Save partial, Later or Discard; rejoin a running exercise after an app crash |
| Follow-ups | `8e7b71f`, `5c4981d`, `839c013`, `9c9a29a`, `08f9d34`, `528d698` | Heart rate and totals, watch elevation on points, 5 s heart-rate delivery, pins keyed by hike ID, journal warning, Incomplete label, pin message and first-screen fixes |

**[owner] Seen working on the watch and phone**
- A watch restart mid-hike, then Save partial: the hike arrived marked incomplete.
- An app crash mid-hike: one hike afterwards, with its pins and details.
- A hike ended with the phone's Bluetooth off arrived later and kept only its own pin.
- A forced journal failure showed the watch warning; the Logbook marked the hike incomplete.
- About 5 s point spacing with the screen off; heart rate on 133 of 133 points with 5 s delivery.
- PIN SAVED now shows once, and a new hike opens on screen 1.

**Not yet reported [unverified]:** a hike of an hour or more; phone absent for a whole hike; duplicate delivery and deleted-hike redelivery on device; force stop; low storage; route-following, SOS and GPX regression pass; the Incomplete label inside a hike; the shortened warning banner.

**Earlier milestones (status as last recorded)**

**Milestone 3A: the approved designs are built and pushed; real-world experimentation is next.** The watch parts of Decision 11 and all of Decision 12 stay deferred.

| Slice | Commit | Build and device evidence |
|---|---|---|
| Planned distance to the watch, Screen 3 (Decision 14) | `44983c1` | [owner] Gradle build had no errors. Delivery, disconnected progress and second-hike behavior not reported [unverified] |
| `sectionStarts` and segment provenance (2, 3) | `0cbc806` | [owner] debug build passed |
| Routing database builder, import, rollback (1, 4, 8) | `e3b08de`, `28a8d8b` | [owner] import works on the phone after the free-space fix. Update and rollback not tried on a device [unverified] |
| Plan mode: connected selection (5, 6) | `3891442` | [owner] confirmed |
| Gap and access warnings and overrides (6, 10) | `9b85f03` | [owner] updated and committed; individual checks not reported |
| Partial segments, trail page map, connector table (9, 5, 7) | `c9cfad0` | Committed. [owner] a later full build passed. Individual phone checks not reported [unverified] |

**Fix slice** (after `c60e470`): old database kept during hikes, unsaved plan persisted, undo for any change, route list flags, planner embedded in Trails, unused sketch removed, Gradle user-home folders untracked. [owner] the full Gradle command passed; this covers part 4 too. Phone behavior not yet tested [unverified].

[owner] A quick run-through shows planning hikes by segment is viable and works.

**Milestone 3B: physical validation and stabilization** (from the owner's phone testing)

| Work | Commit | Evidence |
|---|---|---|
| Batch 1: tap selection, candidate panel and glow, planner layers and location, Back, About attribution. Batch 2: results 5 then 5 more, Clear, catalog line to About | `0d5dcf6` | [owner] debug build passed |
| Offline maps and routing database to Settings, Plan a route in My routes, Last hike removed | `8a4b8f4` | [owner] pushed; build result not reported |
| Route editing; old database removed when idle; size-based storage check; 50-step undo fix | `9bca6de` | [owner] pushed; build result not reported [unverified] |
| Import GPX beside Plan a route; pencil button for Edit; kit update | `b4d731a` | [owner] updated, committed and pushed |

Phone acceptance checks for these have not been reported [unverified].

The test connector (way 1030598406) is **postponed by the owner**: not approved and not in any database Claude knows of.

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

- **:core** (57 main files): geometry and track maths, GPX, routes, sync contract, catalog logic (classifier, search ranking, CSV readers, page rules, context builder).
- **:app** (69): Compose UI, Room catalog, MapLibre maps, storage, sync listener.
- **:wear** (32): Compose for Wear OS, Health Services exercise, sensors, storm alert, SOS.
- 58 test files, 391 `@Test` annotations in the repository **[verified count]**. The app module has none. Claude ran only selected pure-Kotlin core tests with a standalone compiler, and the runtime-builder Python tests.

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
| Watch | Barometric storm alert (gated by GPS altitude) | **Not reliable.** Test tracks had no GPS height, which the gate needs [verified by code reading] |
| Watch and phone | Journaled full-resolution recording, recovery, safe transfer (Stage 1) | See section 2 |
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

- Stage 1 device acceptance (section 2).
- Next proposed: a read-only design for phone-only recording (ROADMAP.md). Not authorized for implementation.

## 7. Major decisions (details in DECISIONS.md)

- Trails = discovery and planning; Hike = following and recording; Logbook = completed hikes and personal history.
- A trail is not a hike. Catalog (rebuildable reference data) and Logbook (personal data) never mix.
- No live trail lookups: the catalog is local. Only coordinates come from a geocoder.
- Connections come only from **shared junction points**, never from names or closeness.
- Lines are shown as separate pieces; nothing is stitched or guessed.
- Context is preserved when exploring; opening another page is explicit.
- Add To Hike comes **after** Trail In Context (D-05). Milestone 3A Decisions 5 and 6 move selection to a Plan mode; a map has replaced the context sketch (D-05, D-21 superseded in part). Navigation is later.
- A planned route keeps its own geometry and OSM provenance; disconnected sections are marked with `sectionStarts`.
- Routing uses individual OSM path segments; shared OSM nodes are what connect them (D-34, D-35).
- Supplemental connectors stay a separate layer, and nothing excluded is added automatically (D-36, D-37). Planned: a separate table inside each state's runtime database, each connector reviewed, unverified ones clearly warned (Milestone 3A Decision 7). The support is built; no connector is approved.
- **Not built:** automatic route finding, mid-segment joins, automatic connectors, watch warnings.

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

**Planner**
- The planner is embedded in the Trails list; the trail page keeps its own browse map, and Plan here opens full screen.
- Planned routes have no elevation. Trimming applies to the first or last stretch only.
- Zoom (13), feature (1,500 per table) and tap limits are untuned.
- Planned routes can be edited only while the installed database draws the same line.
- If a hike end signal never arrives, old-database cleanup waits up to 24 hours.
- A hike the phone never heard from is not detected when cleaning up the old database.
- No app-module tests.
- The manifest detects damage and mismatch, not tampering (not signed).

**Recording (Stage 1)**
- With the screen off, the watch delivers location about every 3 minutes, on or off the wrist. A sudden power loss or restart can lose up to about 3 minutes. [owner] accepts this in favor of battery life.
- Elevation is not trustworthy: the watch's elevation has jumped by up to 79 m while still, and gain has shown up to 65 ft on flat ground.
- Gaps split the GPX, but the phone map and elevation profile still draw across them.
- After a watch restart a hike cannot be continued, only saved as partial.
- Set-aside journals of partial or incomplete hikes are never cleaned up.
- Battery cost of the journal and of 5 s heart-rate delivery has not been measured.

**Product**
- No long outdoor end-to-end test is on record.
- The storm alert must not be relied on.
- Route following has not been verified on a real route in this kit.
- Safety features are missing: overdue check-in, emergency contacts, low-battery safe mode.
- Context view: flat (no terrain, no pinch zoom); its nearby search sees only each trail's main cluster.
- Max heart rate fixed at 185; imperial units only; place search needs internet.

**Process**
- Claude cannot compile; expect occasional build errors on new deliveries.
- A Git problem (Gradle's user home inside the project folder) may still be open; the delivered `.gitignore` does not list those folders.
- Source data exports are outside the repository (RECOVERY.md section 2).

## 9. Immediate roadmap

1. Finish Stage 1 acceptance: one hike of an hour or more (battery, gaps, pins, heart rate) and a short SOS, route-following and GPX check.
2. Design phone-only recording (read-only first).
3. Later: safety settings, Preferences, route groups. Storm-alert altitude source is its own design task.

Milestone 3B and earlier device checks remain open (ROADMAP.md).

The repository is public and stays public for now [owner].

## 10. Working agreements

- Do not modify code or datasets, rebuild the network, or start Android map or route-builder work without the owner's approval.
- Claude implements; Copilot gives independent architecture review.
- The owner builds on Windows (PowerShell, Android Studio), project at `...\Desktop\app\trailhead`, with `.\gradlew :core:testDebugUnitTest :wear:testDebugUnitTest :app:assembleDebug :wear:assembleDebug`.
- The owner commits with a PowerShell script that names each file, then pushes.
- Claude delivers zips to unzip over the project root, and says plainly what was not verified. Zips cannot delete files, so deletions need a script.
- The owner likes **discussion and a plan before implementation** for new milestones, focused scope, and honest trade-offs; and watches Claude usage limits.

**Keeping these documents alive:** after each milestone update this file (sections 2, 5, 6, 8, 9), add any decision to DECISIONS.md, and move items in ROADMAP.md.
