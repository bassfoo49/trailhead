# Trailhead: Architecture and Design Philosophy

The long-term thinking. Current status is in [PROJECT_STATE.md](PROJECT_STATE.md); individual decisions are in [DECISIONS.md](DECISIONS.md).
Sections marked **(intent)** describe design direction that is **not built**.

**Numbering:** "Milestone 3A Decision 4, 5, 6" (section 6.2) are not D-04, D-05 and D-06 in DECISIONS.md.

## 1. The product model

| Surface | Question it answers | Tense |
|---|---|---|
| **Trails** | What is out there, and what can I do from here? | Possibility |
| **Hike** | What am I doing, or about to do? | Now |
| **Logbook** | What have I done? | Past |

Keeping the three apart is the most important structural decision. A screen that mixes them has to answer "is this something I might do, am doing, or did?" for every item. So exploring a trail never changes the current route, and past hikes are never mixed into search results. The one crossing today is deliberate: **Show on map** draws a trail on the Hike map. Approved planning (section 6.2) happens inside Trails and does not add another crossing: Hike stays for following and recording.

## 2. Why a trail is not a hike

A **catalog trail** is *every piece of mapped line that carries one name*. A **hike** is *one person's journey*: a start, an end, a direction, a time, a path actually walked.

| A catalog trail | A hike |
|---|---|
| Has no start or end | Starts and ends somewhere, often not at an end of any trail |
| Its length is a **network length** (all pieces added) | Has a distance walked |
| May be several unrelated places with one name (512 are) | Is one continuous experience |
| May be 500 miles long (Pacific Crest Trail) | Uses a few miles of it |
| May be a few metres of one named connector | Usually strings several trails together |
| Comes from OpenStreetMap, changes with each export | Is the user's own record and never changes by itself |

Consequences that run through the app: the page says **"Trail network length"**, not hike distance; no distance totals are computed for combinations; lines are drawn as separate pieces; long trails are viewed around a junction; "Add To Hike" means collecting candidates, not producing a path.

The example that shaped the design: Three Corner Rock Trail, Three Corner Rock Trail-North and the Pacific Crest Trail are three records, but to a hiker they are one possible outing, joined at two junctions.

## 3. Catalog versus recorded hikes

Two kinds of data with opposite lifetimes. They are stored separately on purpose.

| | Catalog | Recorded hikes and user data |
|---|---|---|
| Nature | Reference data about the world | Personal history |
| Origin | Exports from OpenStreetMap | The watch, the camera, the user |
| Storage | Room/SQLite database built from app assets | Files in the app's private storage |
| On update | **Deleted and rebuilt** | **Never** rebuilt or migrated by a catalog change |
| Identity | `region:trail_id`, **not stable** | Its own ids |
| Trust | Incomplete, sometimes wrong | What actually happened |

So anything of the user's that refers to a catalog trail must **copy what it needs** (name, point, version) and re-find the trail later. Saved trails do this. Never store only a catalog id in user data.

**Recorded hikes may become preferred routes (intent).** A hike you have walked is better evidence than any map line: it is continuous, ordered and proven. A future feature can turn a Logbook entry into a route, and prefer it over catalog geometry for the same ground. That is a copy into the route system, not a change to the Logbook entry.

## 4. Discovery, Planning, Execution, Review

| Stage | Where | Exists today | Missing |
|---|---|---|---|
| **Discovery** | Trails tab | Offline search, nearby, detail page, context view, saved trails | Trail systems, loop hints, elevation, trailheads, map view |
| **Planning** | Trails, Plan mode **(intent, section 6.2)** | GPX import as a route | Segment selection, route building, distances |
| **Execution** | Hike tab and watch | Recording, live phone view, breadcrumb, route following (untested), storm alert, SOS | Progress and ETA, off-route alert, safety check-in |
| **Review** | Logbook | Stats, elevation, map, photos, export, share | Social card, 3D view |

Each stage consumes the previous stage's output: discovery yields **candidates**, planning yields a **route**, execution yields a **recording**, review may feed a route back into planning.

## 5. Watch and phone responsibilities

**The watch is the instrument. The phone is the desk.**

**Approved scope change (built):** planned routes are viewed and followed on the phone. The watch's third screen will show the recorded track and an estimated progress percentage, not a planned route (section 6.2). The current watch still draws a route sent from the phone, and the description below includes that behavior.

| Watch | Phone |
|---|---|
| Starts the hike (only the watch can) | Watches it live; can pause, resume, end |
| Owns sensors, GPS, the exercise session | Shows maps, profile, pins |
| Records the track; packages it when finished | Stores the Logbook, photos, exports |
| Storm alert, SOS, sunset countdown, breadcrumb | Search, discovery, routes, offline map downloads |
| Must work with no phone | Must work with no network |

Reasons: the watch is on the wrist when it matters, and battery and reliability favour one owner of the sensors. Starting a hike from the phone would need a remote-start protocol and was never requested.

**Sync:** live telemetry (about every 3 s) goes by `MessageClient`, because only the latest reading matters. Waypoints, the finished hike and routes go by `DataClient`, which survives disconnections. A final "ended" message is sent before the watch service stops. The phone shows a lost-contact banner after 15 s of silence. Message paths and keys live in `DataLayerContract` in `:core`; changing them breaks mixed watch and phone builds.

### 5.1 Hike durability and transfer (Stage 1)

```
Health Services -> HikeRecorder -> journal (watch) -> package -> outbox
    -> Data Layer -> phone import -> receipt -> acknowledgment -> watch cleanup
```

- **Journal:** `files/recording/<hikeId>.journal`, one CRC-32 checksummed JSON record per line. Flushed per record, forced to storage about every 30 s. The journal is the full-resolution source; the in-memory track is thinned and is used for the screen and as a marked fallback if writing fails.
- **Shared rules (`:core/recording`):** `Journal`, `JournalReplay`, `SafeImport`, `PendingHikes`. Phone-only recording can reuse them. Where each device stores its files is its own choice.
- **Outbox:** the watch keeps the package until the phone acknowledges it, then keeps one backup.
- **Import:** files are forced to storage, the summary makes a hike visible, and a receipt is written before the acknowledgment. A repeat never overwrites; deleted hikes stay deleted.
- **Identity:** telemetry carries `hikeId`, so phone pins and photos stay with their hike.
- **Recovery:** if the app's exercise is still running it is rejoined and the downtime becomes a gap; otherwise the person chooses Save partial, Later or Discard.
- **Install order:** update the phone app before the watch when the package or contract changes.

## 6. Route sources (intent, except GPX)

A **route** is an ordered line the user intends to follow. Where it came from should not matter to the Hike tab or the watch.

```
 GPX file (built) ──────────────┐
 Recorded hike from Logbook ────┤
 OSM segments, Plan mode ───────┼──>  SavedRoute (ordered points + stats)  -->  Hike tab  -->  watch breadcrumb
 Hand-drawn or trailhead-based ─┘
```

The diagram previously showed a "junction chain from catalog" as a source. Milestone 3A Decision 5 supersedes it: planned geometry and connectivity come from the OSM network, not the catalog.

The "watch breadcrumb" step for planned routes is current behavior; showing planned routes on the watch is deferred (section 6.2).

Rules for whoever builds it:
1. Every source produces the existing `SavedRoute` shape and records **which source** made it.
2. A catalog trail's preview lines are **not** a route: they are unordered pieces. Building a route from the catalog needs a noded network computed from the **unsimplified** lines.
3. Prefer evidence in this order when sources overlap: the user's own recording, an explicit GPX, then catalog geometry.
4. Route limits today: 5,000 points stored, 500 sent to the watch.

### 6.1 The segment network (built offline in Python; not in the app)

```
 Geofabrik PBF --> extraction rules --> wa-trail-network.sqlite --+
                                                                  +--> combined in memory
 chosen excluded way(s) --> connector.sqlite (separate layer) ----+
```

This is separate from the search catalog and the app's Room database (D-32, D-36). It replaces "a noded network computed from the unsimplified lines" in rule 2 above as the source for catalog-independent routing. See [NETWORK.md](tools/osm_pipeline/NETWORK.md) and [NETWORK_MILESTONES.md](NETWORK_MILESTONES.md).

**Section breaks (built; see section 6.2).** This section previously left open how disconnected parts would be marked. Milestone 3A approved keeping `SavedRoute`'s flat point list and adding `sectionStarts`; missing or empty means one continuous section. Phone drawing, distance, elevation, GPX and the watch transfer must honor breaks (D-39), and old saved routes must still load. None of this is implemented: `SavedRoute` and `WatchRoute` have no breaks, and an older watch build would draw across them.

Also approved earlier in Milestone 3A, not built: a planned route saves its own geometry plus ordered OSM segment references as provenance. The geometry is authoritative and usable without the network database (D-34). Exact field types are open.

### 6.2 Milestone 3A Decisions 4 to 14

**Implementation status (2026-12-26, `c9cfad0`).** This table supersedes "not built" wording elsewhere in this document, including the text below, which is kept as the design. Device verification is in PROJECT_STATE.md section 2.

| Decision | Built as | Differences and gaps |
|---|---|---|
| 1, 4, 8 | `tools/osm_pipeline/build_runtime.py`, `RoutingInstaller`, `RoutingDatabase`, `HikeMarker` | Unsigned manifest; 256 MB storage margin; a hike unknown to the phone is not detected. Margin is size-based; old version removed when idle |
| 2, 3 | `SavedRoute.sectionStarts`, `SegmentRef` | GPX import still joins track segments |
| 5 | `PlanRouteScreen` embedded in Trails (`PlannerSection`) with full screen; `ContextMap` on the trail page | Two maps rather than one shared Browse and Plan map |
| 6, 9, 10 | `RoutePlan`, `PlanDraft` (persisted, 50-step undo), `RouteEdit` (reopening saved routes), `TapSelection` | Trimming on first or last stretch only |
| 7 | `connector` table (runtime schema 2) | No connector approved |
| 14, watch scope | `ProgressSlot`, `estimatedProgressPercent` | A value serves one hike |
| 11, 12 | Not built | Deferred. Routes with gaps or prohibited parts send no line to the watch |


**Decision 4: geographic indexing.** A SQLite R-tree integrated in each state's routing database. One self-contained database per state; Oregon would be a separate one. No such index exists today.

**Decision 5: catalog for discovery, network for planning.** Catalog v2.2 stays the discovery and search layer, with no runtime matching to network segments. An expandable MapLibre map inside Trails replaces the context sketch. The OSM network supplies planned geometry and connectivity. Hike remains for following and recording.

**Decision 6: connection-aware segment selection.**
- Browse and Plan modes share the same Trails map.
- Plan mode shows nearby network segments only at appropriate zoom levels.
- Selected geometry is highlighted, as are connections from the active route end. The active end can be reversed.
- Other segments stay selectable. A disconnected selection needs **Add Anyway** (D-38) and stays visibly separate (D-39).
- Ambiguous taps need an explicit choice.
- Travel direction, loops, backtracking, Undo and access warnings are supported.
- Catalog v2.2 is a faint, non-selectable reference while planning.

**Decision 7: supplemental connectors.** Each state's runtime database holds connectors in a table logically separate from the extracted segments; the validated original database is not modified. (The Python 2C experiment, shown in section 6.1, still uses a separate file.)
- Each connector is individually reviewed and approved. Excluded roads are never added automatically.
- Approved but unverified connectors may appear in Plan mode, distinctly styled and identified, with a warning on selection.
- Unknown access never means permitted or safe. Explicitly prohibited access is not offered as an ordinary continuation; Decision 10 sets the override.
- Shared OSM nodes join primary and connector segments. Mid-segment joins are unsupported.
- `SavedRoute` provenance records connector identity, source and layer. Saved geometry stays authoritative.
- Any connector change means a newly validated runtime database version with its own checksum.

**Decision 8: database installation and updates.** The app ships without the routing database.
- The indexed runtime file is built and fully validated on a computer; the verified original and its backups are preserved.
- It is transferred by USB, chosen with the system file picker and streamed into app-private storage, apart from routes and hikes.
- Size, SHA-256 and schema compatibility from a trusted manifest, plus a basic spatial query, are checked before atomic activation. A failed import leaves the active version usable.
- No replacement during a planning session. One previous version is kept through a successful restart and validation, then deleted when no planning or hiking session is active.
- Before that cleanup, a new version that fails to open, lacks required tables or indexes, or fails the post-restart test is rolled back; an unrelated crash alone does not count. After cleanup, recovery is a manual reimport.
- One pending update per state. The user is told the transferred file can be deleted; the app does not delete it.
- States are managed independently. Without a usable database only network-dependent planning is unavailable.
- Database changes never modify SavedRoute or Logbook data.

**Decision 9: partial segments.** A planned route may start, end or turn around partway along a segment.
- The mapped geometry is trimmed there; nothing is invented and the database is unchanged.
- Segment identity, direction and the portion used are kept with the route's own trimmed geometry, and distance counts only that portion.
- Out-and-back and repeated traversal are allowed. A mid-segment start, end or reversal creates no junction.
- From a mid-segment endpoint the user may stop, backtrack, or continue along the same segment to an existing end. Another segment connects only through a shared node, otherwise **Add Anyway** applies. The owner may revisit this if it causes practical problems.

**Decision 10: prohibited access.** The same rule covers primary and connector segments.
- Unknown, restricted and prohibited are distinct. Prohibited segments are never ordinary recommended continuations.
- Including one needs a separate, prominent warning and an explicit action such as **Include Prohibited Segment**. If it is also disconnected, **Add Anyway** is needed too.
- The mark stays visible in planning and following and is kept in `SavedRoute` provenance. It does not indicate permission or safety.

**Watch scope (approved after Decision 12, not built).** Screen 3 shows the recorded track, not a planned line, plus Estimated Progress (distance walked over planned distance, capped at 100%, or "Progress unavailable"). Pause/Resume, End Hike, recording and safety functions stay. It is not route position or arrival confirmation. Until route sync changes, a route with breaks or prohibited portions must not be sent to the watch as a flat line.

**Decision 14: planned distance.** On Follow the phone sends the distance and an identifier once, without geometry. The watch stores it, computes progress offline, clears it when that hike ends or is invalidated, shows "Progress unavailable" for a missing or stale value, and acknowledges it before the phone reports success. Not built.

**Decision 11: the watch (deferred, kept for history).** The watch warns when a route with prohibited portions is activated and marks them on the breadcrumb with a pattern or symbol as well as color.
- The phone sends the access ranges; the watch needs no network database and works offline.
- Simplification keeps the boundaries. Section breaks (Decision 2) still apply.
- GPS recording and watch safety features do not depend on the warnings.
- `WatchRoute` carries neither breaks nor access ranges today, and an older watch app would ignore new fields.

**Decision 12: incompatible watches (deferred; rationale applies to any reintroduction).** A route that needs section breaks, prohibited marking or a new payload format is not sent unless the watch app reports support; unknown counts as unsupported. The phone explains, prompts for an update and says whether an earlier route remains on the watch. Ordinary routes still sync. GPS recording and watch safety features are unaffected.

Connectivity means a shared OSM node (D-35). Catalog junction links are for discovery and are not routing connectivity.

**Superseded designs, kept for history** (the original DECISIONS.md entries are unchanged; its Milestone 3A section records the same):

| Entry | Original | Now |
|---|---|---|
| D-05 | Add To Hike is a selection step inside the context view | Selection happens on the Trails map in Plan mode. "Discovery before planning" still holds. |
| D-21 | Flat drawing before a map | The map replaces the drawing. The drawing was the deliberate first step and is still what the app runs. |
| D-36 | Connectors in a separate database, combined in memory | **Superseded in part by Decision 7:** still a separate layer, now a table inside the state database. |
| D-38 | Warn and offer Add Anyway | Unchanged, and applied in Plan mode by Decision 6. |

D-18 (context roles come from junctions) is not changed by these decisions; how the roles look on the map is not yet designed.

**Unresolved**
- **Connectors:** what review and "verified" require; the connector table's exact fields; how the existing Stevens Pass connector is reviewed; mid-segment joins.
- **Access display (Decision 10):** warning wording and visuals; how the phone following view and GPX export carry the mark.
- **Watch Screen 3:** Decision 14 lifecycle details; retiring planned-geometry sync; layout and readability; legacy active routes; device and battery testing.
- **Trimming (Decision 9):** exact representation of the trim position and provenance, and the controls for choosing it.
- **Installation details (Decision 8):** manifest format, storage margin, interruption and restart tests, and what an update means for saved provenance.
- **Section-aware compatibility:** phone and GPX handling of section breaks (watch route drawing is deferred).
- **Performance thresholds:** zoom level, feature limit, tap tolerance, query padding and cache size. To be measured, not guessed.
- **R-tree feasibility:** support in the app's bundled SQLite is unchecked. `segment_id` is text, so the index needs a stable integer key.
- **Selection details:** how the first segment's direction is set; whether a segment touching an earlier part of the route, but not the active end, counts as disconnected; whether travel against `foot_oneway` warns or is blocked; which access states prompt.

## 7. Code architecture

- **`:core` holds the logic** as plain Kotlin with JVM tests: it is the only code that can be reasoned about without a device, and Claude cannot run Android.
- **A model sits between data and drawing.** Example: `TrailContextSource` (three questions about the catalog) feeds `TrailContextBuilder` (pure), which yields a `TrailContext` that any renderer can draw. The flat canvas today, a map later, and Add To Hike selection all reuse it.
- **The catalog database is derived.** Schema changes bump the version and rebuild from assets (version 4 now). No migrations.
- **Optional data fails softly.** A problem loading lines or links must never take search away.
- **Maps:** MapLibre with USGS raster tiles; offline packs; a local style server on `127.0.0.1:28463` (the offline downloader cannot read bundled styles).
- **Network use, complete list:** USGS tiles, Nominatim (coordinates for a typed place only), Open-Meteo (elevations for imported routes). Nothing else, and **no trail query ever**.

## 8. Principles

1. **Offline first.** If it cannot work at a trailhead with no signal, it needs a reason.
2. **Say what the data does not know.** "Network length", "no mapped junction", "outside this view".
3. **Show, do not invent.** No stitched lines, no inferred connections, no estimated hike distances.
4. **Keep the user's place.** Exploration should not throw away what they were looking at.
5. **Small verified steps.** Data, then logic with tests, then screen.
