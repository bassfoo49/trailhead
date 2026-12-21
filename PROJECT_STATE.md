# PROJECT_STATE.md — Trailhead

Long-term project state for the Trailhead hiking application (Wear OS watch app + Android phone app + shared core).
Written 2026-12-04. Read this before any major development work. It is a decision record, not a changelog.

---

## 0. How to use this document

### 0.1 Provenance tags

Every non-obvious claim is tagged so future sessions know how much to trust it.

| Tag | Meaning |
|---|---|
| **[observed]** | Seen directly in the conversation: code written and delivered, files analysed, numbers computed, or results the owner reported. |
| **[owner]** | Stated by the owner, but the underlying work or evidence was never shown to Claude (all QGIS work, the GeoPackages, the benchmark workbook). Treat as true but unverified. |
| **[inferred]** | Claude's reasoning from evidence. A hypothesis, not a fact. Re-check before relying on it. |
| **[unverified]** | Believed to work but never confirmed on a device or by a compile/test run Claude could see. |

### 0.2 Ground rules for any future Claude session

1. **The owner's repository is the source of truth, not Claude's sandbox.** Claude has no Android SDK, no compiler, and no Gradle. Every line of Kotlin Claude delivers has been checked only by hand and by a bracket/import scanner. The owner builds and reports errors. The owner may have fixed compile errors locally without telling Claude, so the repo can differ from Claude's last copy. Ask before assuming.
2. **Sandboxes reset.** `/home/claude/trailhead` has disappeared once. It can be rebuilt by unzipping the delivered zips, in order, over each other (list in section 5.4), but zips cannot delete files, so deleted files reappear and must be removed again.
3. **Deliver changes as a zip that is unzipped over the project root**, and **always call `present_files`**. A zip that is created but not presented never reaches the owner (this happened with `trail-catalog.zip`).
4. **When a zip removes code, ship a PowerShell delete script** (`cleanup-overpass.ps1` is the model).
5. **Prefer the smallest change.** The owner repeatedly asks for minimal, scoped changes and for "no redesign". Do not refactor beyond the request.
6. **Be honest about what is unverified.** The owner has been burned by confident claims (see Overpass history, section 8.1).
7. Earlier raw history (before the first context compaction) is at `/mnt/transcripts/2026-12-01-02-19-09-trailhead-android-wear-hiking-app.txt` (about 2 MB). It may not persist. It contains the original brief and the owner's early feedback; this document already carries what matters from it.

### 0.3 Corrections and updates, 2026-12-04 (read this first; it supersedes older text below)

Found while building Trail Preview, by comparing the catalog with its own geometry. **[observed]**

1. **Catalog lengths were wrong by about +49%.** `distance_miles` in the v2, v2.1 and v2.2 exports equals each trail's length measured in **Web Mercator** (median ratio 1.0000, 5th to 95th percentile 0.996 to 1.005), which stretches distances by 1/cos(latitude). Real lengths come from the lines: Dog Mountain Trail 4.18 mi (export said 5.99), Three Corner Rock 8.02 (11.50), Lake Serene 2.91 (4.33), Mailbox Peak 4.97 (7.36), Ape Canyon 4.30 (6.21), Pacific Crest Trail **498.6** (736.95), Wonderland 85.5 (125.1), Boundary Trail 97.8 (147.1). **The app now ships recomputed lengths** (`distance_miles_original` keeps the export's value). Fix it at the source in QGIS (measure on the ellipsoid, or reproject to a metric CRS first) so the next export is right.
2. **So the "giant merged trails" were mostly this bug, not merging.** Older statements in this file that the Pacific Crest Trail is "737 miles" or that lengths show "dissolved network length" blame the wrong cause; the 498.6-mile figure is believable for Washington's PCT. Real same-name merging exists but is smaller (see 3).
3. **Same-name merging, measured on the lines:** 7,031 of 7,543 trails (93%) are one connected cluster; **512 (6.8%) have two or more separate clusters**, 354 of them 10 or more miles apart (Elk Creek Trail: two clusters 339 miles apart, 2 miles of trail in total; Overlook Trail: seven clusters 303 miles apart). Only 6 trails are 100 miles or longer.
4. **The catalog's search point is unreliable for those trails.** 600 trails (8.0%) have a search point more than 0.25 mi from every line of the trail itself, 297 more than 5 mi, 122 more than 25 mi, 4 more than 100 mi (it is a centroid of scattered pieces). Nearby search places them at spots where the trail is not.
5. **Trail ids are renumbered by every export.** v2.2 has exactly the same 7,543 names and lengths as v2.1, yet **none** of the ids is the same (Three Corner Rock Trail was 5987, now 4266). A catalog and its geometry are a pair; never mix files from different exports. Anything saved by id (favourites, geometry) must also keep the name and point.
6. **v2.2 = v2.1's catalog plus synchronized geometry.** `wa_trails_catalog_v2_2.csv` and `wa_trails_catalog_v2_2_geometry.gpkg` (EPSG:4326, 7,543 MultiLineString features, one per trail, same ids). The GeoPackage also carries leftover OpenStreetMap columns (`osm_id`, `highway`, `other_tags`) taken from one arbitrary piece of each dissolved trail; **do not use them**.
7. **Trail Preview proof-of-concept is built** (zip `trail-preview`): Search, select a trail, "Show on map" draws the trail's real lines and zooms to them. No following, routing or navigation. Unverified on a phone **[unverified]**. Details in 3.7.

### 0.4 Trail Detail Page: accepted decisions and delivery 1 (2026-12-04)

Owner decisions **[owner]**: shared junction points are the **only** signal that drives future hike planning; near misses and name-family matches are informational only; routing, navigation, trailheads and hike generation stay deferred; search stays unchanged. Trail Detail Page V1 decisions: **25 miles is the "Long trail" threshold** (11 trails); **five connections shown by default, with "Show all"**; the length is labelled **"Trail network length"** with a short note; the page **replaces the current dialog**, mirroring the Logbook's existing pattern (the tab's content is replaced by a detail screen); built in two deliveries.

**Delivery 1 (zip `trail-links`, built): data and database support. No visible change in the app.** **[observed]**
- `tools/prepare_trail_geometry.py` now also writes `<state>-hiking-links-<version>.csv` (`trail_a, trail_b, kind, lat, lon, shared`; 7,317 places where two trails meet, 6,983 trail pairs, 305 KB) and two more geometry columns (`clusters`, `spread_mi`). Links are junctions only: two trails share a point with identical coordinates, computed from the **original unsimplified** lines (the simplified preview lines may have lost junction points). Shared points within a few hundred metres count as one place; `shared` is how many points make it up (5 or more means the trails run together). Trails with junk names get no links.
- Database schema version 3: new `trail_links` table (each meeting stored from both trails' sides, indexed by trail), cluster columns on `trail_geometry`, `links_version` on `catalog_regions`. Same version-lock rule as the geometry: a links file is imported only with the catalog of the same version.
- `core`: `LinksCsv`, `Connection` / `ConnectionList` (groups junctions per connecting trail, nearest first from a reference point or alphabetical, hides roads by default, flags trails that run together and same-name spellings), `TrailLink`, `TrailCatalog.links(uid)`.
- Optional imports (lines, links) are now wrapped so a failure cannot turn the catalog's state into "Failed" and take search away.
- **Acceptance chain verified in the data, and as a unit test against the real files:** Three Corner Rock Trail meets only Three Corner Rock Trail-North (45.7318, -122.0484); the North trail meets the Pacific Crest Trail (45.7363, -122.0431); Three Corner Rock Trail and the PCT do **not** meet directly. Seen from that junction, the PCT's nearest connection is the North trail, then Snag Creek Trail.
- Measured: 5,802 of 7,543 trails (77%) meet at least one other; median 1 neighbour, p90 4, p99 9; Pacific Crest Trail 182, Boundary Trail 59, Wonderland Trail 30; Klickitat Trail 0 (29 mi, long and disconnected); 320 pairs meet in more than one separate place; 12 places where two trails run together.
- **Even the Pacific Crest Trail is five separate clusters in this catalog** (spread up to 162 miles): gaps in the mapped data (road sections, unmapped stretches). A "long trail" is not one connected line, and the page must not imply it is.
- Of the 8 trails with 20+ connections only 3 are long; the other five are generic names (Ridge Trail: 29 connections, 11.8 mi) whose connections come from several unrelated places. The hub rule must therefore cover long **and** scattered trails.
- A long or scattered trail's search point is meaningless (a centroid), so the connection list is never ordered by it; with no other reference it falls back to alphabetical.

**Delivery 2 (zip `trail-detail-page`, built; not yet run on a phone [unverified]): the Trail Detail Page.** A full page that replaces the old dialog, built like the Logbook's hike page (a top bar with Back, then cards; the Trails tab's content is replaced while a trail is open, with `BackHandler`). Tapping a connecting trail opens its page on a back stack. Contents: name, state and kind; a facts card (**Trail network length**, pieces, connections) with the line "Trail network length is the combined length of every mapped piece that carries this name. It is not a hike distance."; a notes card; a sketch; **Show on map** (the same call as before: the real lines on the Hike map) and **Save trail**; and **Connects to** (five shown, "Show all N"). The sketch (`TrailSketch`) is a flat canvas drawing of all pieces with dots at junctions, reusing `BreadcrumbProjector`; a trail used in several places shows only the place nearest its search point, a long trail is drawn whole. Notes (`TrailPage.notes`, in `:core`, unit-tested including against the real files): **long trail** (25 mi or more: the length is the whole trail, not a hike), **separate stretches/places** (scattered trails, with the largest gap), **no mapped connections**, road-like, and no lines. Connections come from `ConnectionList` (hiking trails only unless "Include forest roads" is on), ordered nearest-first from the place searched or the phone, else alphabetical, **never** from the trail's own search point. **Saved trails** (`SavedTrailsRepository`, file `saved-trails.json` in the app's private files, written atomically) keep name, point, state and catalog version; the id is trusted only while the catalog version is unchanged, otherwise the entry is re-found by exact name and nearest point (5 miles to count as the same trail, 25 to re-link). A "Saved trails" section on the Trails tab lists them. No planning, routing, navigation or trailheads.

### 0.5 Trail In Context (zip `trail-context`, built; not yet run on a phone [unverified])

Spec: `docs/TRAIL_IN_CONTEXT_SPEC.md`. Product model kept: **Trails = discovery, Hike = current or planned route, Logbook = completed hikes.** The Trail Detail Page's sketch (one trail on a blank background) is replaced by a **Context card** that keeps the page trail, the trails it connects to, trails one step further, and nearby unconnected lines in view together, drawn flat (no map).

- **Roles come only from mapped junctions**: SELECTED (page trail, magenta, thick), DIRECT (teal, solid), SECOND_RING (light teal, dashed; remembers the direct trail it is "through"), NEARBY (grey, thin, dimmed). Nearness never makes a trail "connected".
- **Window**: the trail's main-cluster box plus a margin of **1 mile** (Wider/Closer steps **1, 2, 4**). A **long trail (25 mi or more) or a trail over 10 miles across (46 trails)** is viewed around an **anchor** instead: the junction the user came through; else the junction nearest the place searched or the phone; else an **overview** (the whole trail and its junctions, no surroundings). The trail's own search point is never an anchor.
- **Caps**: second ring 12, nearby 40 (with "N more not drawn"); roads, streets and city walkways follow the existing forest-road switch. Lines are clipped to the window (a segment is kept if its bounding box touches it), so a long trail contributes only the stretch in view.
- **Selection preserves context**: tapping a line, a legend chip or a Connects to row only highlights it (amber) and fills a focus card with its relationship ("Connected through Three Corner Rock Trail-North. No mapped junction with this trail."). **Open page is the only navigation**, and it opens the next page anchored on the shared junction, so the previous trail stays in view as a direct connection. Connects to rows now **select first** and scroll up to the card. **Show on map is unchanged.**
- **Reach line** ("Within two steps of the Pacific Crest Trail, through Three Corner Rock Trail-North.") when a long trail is within two steps.
- **No new data files, no schema change.** New: `TrailContextSource` (box query over the geometry table's stored boxes, links, batch geometry), `TrailContextBuilder`, `ContextWindow`, `ReachLine`, `ContextText` in `:core`; `TrailContextCard` and the flat canvas (`TrailContextCanvas`, in `TrailSketch.kt`) in the app. `TrailCatalog` now extends `TrailContextSource`. Log tag `TrailContext` reports counts, points and build time.
- **Expected views, from an independent reference implementation and unit-tested against the real files:** Three Corner Rock Trail: direct North, second ring PCT, nearby 0. North: direct PCT and Three Corner Rock, nearby 1. PCT anchored at the North junction: direct North, second ring Three Corner Rock (1 mi and 2 mi), and at 4 mi 6 direct (Cedar Mountain, Heartbreak Ridge, Sedum Ridge, Snag Creek, North, West Table Mountain), 2 second ring, 3 nearby. Round Lake Loop: 3 direct, 9 second ring, 10 nearby. Dog Mountain: 3 direct, nothing else.
- **Measured sizes** (1,417 ordinary hiking trails, 1 mile): everything drawn median 8, p90 41, p99 124, max 173; second ring over its cap in 24 views, nearby over its cap in 113.
- **Known limits**: the box query uses each trail's **main cluster** only, so a scattered trail's other clusters are not found (7% of trails); the flat drawing has no terrain and no pinch zoom; second-ring trails through a long direct trail can still be many (capped); Round Lake Loop's second ring includes both "Lilly Fields Trail" and "Lily Fields Trail", a spelling duplicate in the data.
- **Deferred**: loop hints, Add To Hike (it will become selection in this view), a map-based renderer, distance totals, catalog v3.

---

## 1. The project in one page

**What it is:** a hiking ecosystem for one owner (Samsung Galaxy Watch 8 + Android phone, Windows development machine). The watch records the hike and shows a glanceable HUD; the phone shows the map, live stats, logbook, offline maps, and now an offline trail catalog for finding trails.

**Original brief [observed]:** two modules (`app`, `wear`), MapLibre offline vector maps, GPX import, 3D path viewer, pack-weight calculator, overdue check-in SMS, low-battery safe mode, Health Services telemetry, barometric storm alerts, Data Layer sync.

**What exists today:**

| Area | State |
|---|---|
| Watch HUD, Health Services recording, barometer storm alert, SOS screen, sunrise/sunset | Built; owner tested on a real Galaxy Watch 8; storm alert confirmed via debug trigger **[observed]** |
| Watch to phone live sync, finished-hike package, phone-to-watch commands | Built; owner confirmed it works **[observed]** |
| Phone app: Trails, Hike, Logbook, Settings tabs | Built; owner reports it works well **[observed]** |
| USGS topo/satellite maps with offline areas, protected base map, cache controls | Built; owner confirmed offline behaviour works **[observed]** |
| GPX import, follow a route, route on phone map and watch breadcrumb | Built, compiles, **never tested with a real GPX** (owner has none) **[unverified]** |
| Offline trail catalog (Room + FTS5): nearby, near a place, by name, roads hidden | Built; owner reports it works (reported with v1/v2). **Now ships catalog v2.2** with recomputed lengths **and the real lines of every trail** (`wa-hiking-geometry-v2.2.csv`); "Show on map" draws them **[owner-reported for v1/v2; v2.2 and the preview not yet reported]** |
| Following a catalog trail (needs a stored line) | **Not possible yet.** The catalog has no geometry. |
| 3D viewer, overdue check-in, safe mode, social share card, route progress/ETA | **Not built** |

**The honest headline:** the instrumentation (watch, sync, maps) is the strongest part. The trail discovery data is the weakest part and has already been rebuilt twice. The thing the owner most wants, loading a trail into the Hike screen, does not work yet because the catalog contains search points and lengths but no lines.

---

## 2. Working environment and agreements

- **Owner environment:** Windows, PowerShell, Android Studio ("Rabbit 2 | 2026.2.2" at the time), real Galaxy Watch 8 plus an Android phone. Builds run as `.\gradlew ...`. `adb` is at `%LOCALAPPDATA%\Android\Sdk\platform-tools` and is **not on PATH**.
- **Git:** the owner commits. **Known hazard:** a Gradle user-home folder ended up inside the project root (`caches/`, `.tmp/` at the repo root), and `git add .` failed with "Permission denied" on `caches/9.5.0/fileContent/fileContent.lock` while Gradle was running. The `.gitignore` only contains `*.iml`, `.gradle/`, `local.properties`, `.idea/`, `build/`, `.DS_Store`. Fix steps were given (stop daemon, ignore `/caches/ /daemon/ /wrapper/ /native/ /notifications/ /jdks/ /.tmp/ /kotlin-profile/`, set Gradle user home back to default). **Whether the owner completed this is unknown.** Do not delete the project's own `gradle\wrapper` folder.
- **Typical loop:** Claude writes a slice, zips it, owner unzips over the project, runs `.\gradlew :core:testDebugUnitTest :wear:assembleDebug :app:assembleDebug`, pastes errors or screenshots, Claude fixes.
- **Owner's style:** short messages, "Continue", screenshots of real devices, strong opinions on UI behaviour (see section 3.6), dislikes surprise network use and automatic lookups, wants Cancel buttons on slow things, and is conscious of usage limits (asked whether a small task would exceed the weekly limit). Keep tasks small and scoped.
- **Recurring technical pitfalls:**
  - Kotlin block comments **nest**. A `/*` inside a comment broke `WearListenerService` once ("Unclosed comment"). Never write `/*` inside comments (including paths like `/th/data/*`).
  - MapLibre 11.x callbacks take non-null parameters, and `id`/`metadata` are properties.
  - `:core` is an **Android library module**, not a plain JVM module. Its unit tests run on the local JVM with `android.jar` stubs, so `org.json` and similar Android classes are stubs there. Core parsing uses `kotlinx.serialization`.
  - Unit tests in `:core` that read files use paths relative to `core/` (for example `../app/src/main/assets/...`) and skip themselves if the file is missing.

---

## 3. Current Architecture

### 3.1 Modules and toolchain

| Module | Role | Notes |
|---|---|---|
| `:core` | Pure Kotlin logic: models, sync contract/codecs, GPX, geo maths, live-hike tracker, route builder, catalog search logic | Android library; minSdk 30, compileSdk 34. All logic that can be unit-tested lives here. |
| `:app` | Phone app (Compose) | minSdk 34, targetSdk 34, **compileSdk raised 34 to 36** for the catalog slice (Room/SQLite). The raise was precautionary; whether it was strictly required is **[unverified]**. |
| `:wear` | Watch app (Compose for Wear) | minSdk 30, compile/targetSdk 36. |

Same `applicationId` on both: `com.trailhead.hike`. Package roots: `com.trailhead.core`, `com.trailhead.app`, `com.trailhead.wear`.

**Pinned versions that build [observed]:** Gradle wrapper **9.5.0** (9.6.0 broke AGP 8.13.2), AGP **8.13.2**, Kotlin **2.2.21**, Health Services **1.1.0**, MapLibre android-sdk **11.5.2** (package `org.maplibre.android`), play-services-wearable **18.2.0**, junit **4.13.2**. Added by the catalog slice: KSP **2.3.0**, Room **2.8.4**, androidx.sqlite / sqlite-bundled **2.6.2**. These last three were chosen from documentation/issue searches and **the owner reports the app works**, but Claude never saw the build log **[unverified by Claude]**. The owner skipped the optional Gradle daemon toolchain. Version catalog: `gradle/libs.versions.toml`.

### 3.2 Watch app (`wear/src/main/kotlin/com/trailhead/wear/`)

- **UI:** pure black AMOLED Compose, 4-page pager: (1) Vitals HUD, (2) Stats + sun countdown, (3) Controls + breadcrumb, (4) SOS/coordinates. Swipe-to-dismiss disabled via theme. Hold-to-end button.
- **Recording:** `ExerciseService` (foreground service, types health|location) drives `ExerciseClient` with exercise type HIKING (falls back to WALKING/WORKOUT). `HikeRecorder` keeps a track point at least 5 s apart, a telemetry sample every 30 s, heart-rate stats, and builds the finished package with a GPX. Heart-rate permission is `health.READ_HEART_RATE` on API 36 and `BODY_SENSORS` on 35 and below. Starting a hike happens **only on the watch**.
- **Storm monitor:** `TYPE_PRESSURE` sensor (5 s period, 30 s batching). `StormDropDetector` uses 1 h and 3 h windows with thresholds 1.5 / 2.5 hPa, is gated by GPS altitude (a drop only counts if altitude changed by 15 m or less, with a climb credit of 0.12 hPa per metre), and has hysteresis. Pressure altitude is GPS-calibrated (`BarometricAltitude`). Alerts: haptic, high-priority notification, sticky full-screen overlay with a DISMISS button. Debug trigger: `adb shell am start -n com.trailhead.hike/com.trailhead.wear.MainActivity --es debug storm` (debug builds; log tag `TrailheadStorm`).
- **Sun:** `SunCalculator` (NOAA, offline). Shows sunset countdown; after dark shows a countdown to sunrise.
- **Simulation:** the emulator defaults to a simulated hike (`--ez simulate true/false` intent extra overrides).
- **Route on watch:** `WatchRouteRepository` persists `active-route.json` and draws the route as a dashed orange line on the breadcrumb (log tag `TrailheadRoute`). `[unverified]` with a real route.
- **Fixed max heart rate:** 185 (no setting yet).

### 3.3 Watch-to-phone sync (`core/sync/DataLayerContract.kt`)

| What | Mechanism | Why |
|---|---|---|
| Live telemetry (every 3 s) | `MessageClient` `/th/msg/telemetry` | Ephemeral; only the latest matters |
| Phone commands PAUSE/RESUME/END | `MessageClient` `/th/msg/command` | Immediate |
| Waypoint pins | `DataClient` assets `/th/data/waypoint/` | Must survive disconnects |
| Finished hike package (GPX + metrics) | `DataClient` `/th/data/hike/package` | Durable handoff |
| Active route phone to watch | `DataClient` `/th/data/route/active` (route simplified to at most 500 points) | Watch has limited memory and a small screen |

A final ENDED telemetry packet is sent before the watch service shuts down. Without it the phone showed "lost contact" after End. `WearListenerService` on the phone renames a hike to the followed trail's name; the phone shows a lost-contact banner after 15 s of silence.

### 3.4 Phone app (`app/src/main/kotlin/com/trailhead/app/`)

Tabs, left to right (owner's explicit order): **Trails, Hike, Logbook, Settings** (`ui/TrailheadApp.kt`).

- **Trails tab** (`ui/trails/`): name search bar, "Nearby trails" card (use my location or "Enter a place"), "Include forest roads, streets and city walkways" switch, result list (25 shown, "Show more"), a **Saved trails** section, My routes (GPX import/follow/delete), Offline maps list. Tapping a result opens the **Trail Detail Page** (`TrailDetailScreen`), which replaced the old dialog; there is no "Follow route" on catalog trails.
- **Hike tab** (`ui/hike/`): with no hike, a map, a watch-reachable check, steps, and a Following card; during a hike, a dashboard (map with orange route and green breadcrumb, `HikeStatsCard` with hero time, HR zone, pace, elevation, gain, calories, steps, pressure, sunset, battery; live elevation chart; waypoints card with photos; watch controls). The "Pause/Resume/End" buttons appear only when a hike exists (owner complaint).
- **Logbook** (`ui/logbook/`): list with delete + undo (trash directory), rename; detail screen in the owner's specified order: trail name (editable if not from a GPX), trailhead photo "+", stats tile, route map tile, elevation profile, pins each with a photo "+".
- **Settings** (`ui/settings/`): **Map storage** card (clear map cache, delete all offline maps, basic-map status/download). Everything else is a "coming soon" placeholder: overdue check-in, emergency contacts, low-battery safe mode, preferences. The pack-weight calculator was removed at the owner's request.
- **Persistence:** `HikeStore` keeps `filesDir/hikes/*.json, .summary.json, .gpx, .meta.json` plus a trash dir; `PendingHikeStore`; `PhotoStore`; `RouteStore`; active route in SharedPreferences "trailhead". `HikeSharing` shares text + GPX via FileProvider (a social image card does **not** exist).

### 3.5 Maps and offline maps (`app/.../maps/`, `ui/map/`)

- **Tiles:** USGS The National Map raster tiles, topo (`usgs_topo.json`) and imagery (`usgs_imagery.json`), styles in `app/src/main/assets/`. **US only.** Both styles contain a plain `background` layer so a missing tile is a tan square, not a black box.
- **Offline areas:** MapLibre `OfflineManager` regions, zoom 7 to 15, at most 12,000 tiles per layer, with size estimates before download. Downloaded areas are outlined in blue on the Hike map.
- **`LocalStyleServer`:** a loopback HTTP server on **port 28463**. MapLibre's offline downloader fetches a region's style over HTTP and cannot read `asset://` styles, so the style is served locally. `network_security_config` permits cleartext only to `127.0.0.1`.
- **Ambient cache vs offline packs:** tiles you merely look at are cached automatically, persist across app restarts, are size-limited (oldest dropped first), and **survive deleting an offline area** (the owner saw a deleted area stay sharp). "Clear map cache" (`clearAmbientCache`) removes only these.
- **Protected basic map:** a pack named "Basic US map" (topo, contiguous US, zoom 0 to 6) marked `base=true` in the pack metadata. It downloads automatically at app start **on unmetered networks only**, "Delete all offline maps" and "Clear map cache" never touch it, and it has no delete button. Its size (about 11 MB) is an **estimate, never measured** **[unverified]**. Satellite has no basic map.
- **Camera:** `MapViewport` singleton preserves the camera across tab changes and scrolling (a bug where the map zoomed to the whole world after scrolling was fixed). `MapFocus` holds a chosen catalog trail; the Hike map draws a magenta marker and moves there once.
- **Offline notice:** `rememberIsOnline()` shows "Offline: showing saved maps only" on the map.

### 3.6 Owner's UI specifications (do not "improve" these without asking)

- Watch screen 1: no heart-rate zone rings, edge arcs or circular progress; BPM digits are still zone-coloured. Label is **HIKE TIME** (not "MOVING"). Calories labelled **CALORIES**. The sunset countdown keeps running while paused (world clock, not hike clock). After dark, screen 2 counts down to sunrise. After End: scrollable summary with a DONE button that returns to the start screen.
- Owner plans a **final layout shuffle** near the end for aesthetics.
- Units are **imperial**.
- Maps **US-only is acceptable** (owner agreed).

### 3.7 Trail catalog and search (the current discovery architecture)

Offline-first. **No trail query ever goes to a server.** Built in `app/.../catalog/` and `core/.../catalog/`.

```
assets/catalog/<state>-hiking-catalog-<version>.csv      e.g. wa-hiking-catalog-v2.2.csv
assets/catalog/<state>-hiking-geometry-<version>.csv     same version: the trails' real lines (see below)
   | CatalogImporter (first launch, or when a newer version file appears)
   v
Room DB  trail_catalog.db  (BundledSQLiteDriver, because Android's SQLite has no FTS5)
   trails (id PK, uid UNIQUE "wa:<trail_id>", region, trail_id, name, search_name,
           length_miles, search_lat, search_lon, fclass, hiking, ref, osm_id)
   catalog_regions (region, version, trail_count, bounds, geometry_version)
   trail_geometry (uid, encoded polyline)     <- table and importer exist, EMPTY today
   trail_fts  FTS5(name, search_name) external-content over trails,
              tokenize unicode61 remove_diacritics 2, prefix '2 3 4'
   | RoomTrailCatalog : TrailCatalog (repository)
   v
TrailFinder (facade: nearby / byName / hasGeometry / routeFor)  ->  TrailsTab
PlaceFinder (Nominatim, US only)  -> coordinates only, never trails
```

- **Import:** files are discovered by name pattern `^([a-z]{2,8})-hiking-catalog-(v\d+(?:\.\d+)*)\.csv$` (so `v2`, `v2.1` and `v3` are all valid; `v2_1` is **not**). Versions are ordered by their numbers (`CatalogVersion`: v2 < v2.1 < v3 < v10). **Only the newest version per state is used**, and the stored version string (e.g. `v2.1`) decides whether a state is re-imported. A file's rows replace that state's rows in one transaction; the FTS index is rebuilt after an import (or if the index table was just created). Junk rows (name with fewer than two letters/digits, missing or impossible coordinates, 0,0) are skipped. A repeated `trail_id` gets a suffix (`id~2`) instead of overwriting. Columns are read **by header name**, so order does not matter. Required: `name`, `search_lat`, `search_lon`. Used if present: `trail_id`, `distance_miles` (stored as `length_miles`), `fclass` (default `path`), `ref`, `osm_id`. `search_name` from the file is ignored; the app regenerates its own.
- **`search_name` generation:** lower case, accents removed, apostrophes dropped ("Millie's" to "millies"), punctuation to spaces, plus short/long forms (mt/mount, mtn/mountain, lk/lake, cr/creek, fk/fork, pt/point, rdg/ridge) and the reference number.
- **Hiking classifier** (`TrailClassifier`): every row is kept but flagged `hiking` or not; non-hiking is hidden by default. A name is not hiking if it starts like a forest/road route ("Forest Road...", "NF-", "FR 12"), or has no trail word and ends in a road word (road, street, avenue, drive, lane, way, ... optionally followed by a direction/number), or is a route code ("92-9", "C-9110", "I5"), or contains a city-walkway word (station, mezzanine, stairs, steps, plaza, bridge, corridor, ...), or is a `track` with no scenic word. **A trail word (trail, path, loop, greenway, ...) overrides road/urban words** ("Rim Drive Trail" stays). Accuracy was only spot-checked; there is no labelled test set.
- **Nearby / near a place:** indexed rectangle on `(search_lat, search_lon)`, then exact great-circle distance in Kotlin, default **15 miles**, nearest first, up to 200. Rows show distance from the search point, length, and kind. If the point is outside the loaded states' bounds (plus 10 mi) the screen says the area is not in the catalog.
- **Near a place:** `PlaceFinder` calls Nominatim (`countrycodes=us`, 5 results) for coordinates only; picking a result runs the nearby search. Needs internet; no cache.
- **By name:** (1) FTS5 `"w1"* AND "w2"*` over the significant words (filler like "trail"/"loop" is not required); only if empty, (2) spelling correction against every word in the catalog (in memory; edit distance 1 for words up to 5 letters, 2 above, words under 4 letters never corrected) then FTS again; only if still empty and more than one word, (3) any-word match keeping trails that match at least half the typed words, and the screen says "No trail matches every word." Ranking (`NameRanker`): coverage of typed words (60), exact name (+40), name starts with query (+20), contains (+10), minus 1.5 per extra word, +6 for hiking, up to +15 for nearness, small length bonus. If FTS5 is unavailable on a device, search falls back to a plain scan.
- **Show on map (Trail Preview):** the detail dialog's "Show on map" asks `TrailFinder.previewGeometry`, which returns the trail's separate pieces and a zoom box; `MapFocus` carries them to the Hike map, which draws every piece in magenta with a white edge (`MapOverlays.setPreview`) and zooms to the box (`fitCamera`). If the catalog has no lines for a trail, only a dot at its search point is shown. A `TrailPreview` log line reports pieces, points and milliseconds after the tap. **Following is not offered**: `TrailFinder.routeFor` still exists but nothing calls it, because the stored pieces are unordered parts of a network, not a path.
- **Geometry (built, in use):** the file `<state>-hiking-geometry-<version>.csv` has columns `trail_id`, `polylines` (every separate piece as an encoded polyline, pieces separated by a single space), `points`, and `fit_s, fit_w, fit_n, fit_e` (the box around the cluster of pieces nearest the trail's search point, so a scattered trail does not zoom out to the whole state). It is made by `tools/prepare_trail_geometry.py` from the GeoPackage: lines simplified to about 3 m (harder for the longest trail to stay under 12,000 points), lengths recomputed on the sphere, 7,543 trails, 451,000 points, 1.9 MB. The importer loads it unchanged after the catalog is ready (nothing is joined or simplified on the phone) and **only if its version equals the catalog's version**. Table `trail_geometry` (uid, polyline, points, fit columns); database schema version 2. The old WKT importer path and `Wkt`, `WayStitcher` remain in `:core` unused.

### 3.8 Routes (`app/.../routes/`, `core/route/`)

GPX import (`GpxParser`: track, else route; skips invalid coordinates), `RouteBuilder` (stats from full points, stores up to 5,000 points, `forWatch` up to 500), `RouteRepository` (import/follow/stop/delete, sync to watch). `SavedRoute` has an `elevationEstimated` flag; the UI prefixes gain/loss with "~" and shows a caption when true. Elevation lookup (`ElevationClient`, Open-Meteo, batches of 100) is only ever used for routes without GPS altitude.

---

## 4. Current Data Sources

| Source | Used for | Limits / terms | Status |
|---|---|---|---|
| **Bundled trail catalog + geometry** (derived from OpenStreetMap by the owner in QGIS; `wa-hiking-catalog-v2.2.csv` and `wa-hiking-geometry-v2.2.csv`) | All trail discovery, and the trail preview lines | Static; lengths recomputed from the lines; ids differ in every export; see section 6 and 0.3 | In use |
| **USGS The National Map** (`basemap.nationalmap.gov`, USGSTopo and USGSImageryOnly) | Map tiles, offline areas | Public domain, no key, **US only**, raster only | In use |
| **OpenStreetMap Nominatim** | Turning a typed place into coordinates | Usage policy: about 1 request per second, identifying User-Agent, not for bulk. **Fine for one person; a public release would need its own geocoder or a paid service.** US only (`countrycodes=us`) | In use; needs internet |
| **Open-Meteo Elevation API** (Copernicus 90 m DEM) | Estimated heights for followed routes | 100 points per request; attribution required; free tier is non-commercial | Coded, effectively dormant |
| **Watch sensors** (Health Services, `TYPE_PRESSURE`, GPS) | All telemetry | n/a | In use |
| **Phone location** (fused/GPS/network) | Nearby search, map puck | Fused provider falls back to Wi-Fi/mobile network; card shows source and accuracy | In use |
| ~~Overpass API (public servers)~~ | ~~Live trail search~~ | **Removed.** See 8.1 | Dead |

---

## 5. Project assets

### 5.1 Code assets worth knowing

| Path | Purpose |
|---|---|
| `core/.../model/` | `TrackPoint`, `Waypoint`, `WatchTelemetry`, `HikePackage`, `HikeMeta`, `SavedRoute` |
| `core/.../sync/DataLayerContract.kt` | Paths, keys, `HikeCommand`, `TrailCodec` (JSON) |
| `core/.../geo/` | `TrackMath` (haversine, elevation profile), `PolylineSimplifier`, `BreadcrumbProjector`, tile math |
| `core/.../live/LiveHikeTracker.kt` | Phone-side live state machine NONE/ACTIVE/ENDED |
| `core/.../catalog/` | `TrailRecord` + `TrailCatalog` interface, `SearchText`, `FtsQuery`, `GeoSearch`, `FuzzyVocabulary`, `NameRanker`, `TrailClassifier`, `CsvParser`, `CatalogCsv`, `Wkt`, `PolylineCodec` |
| `core/.../osm/` | Only `Place`/`PlaceParser` (geocoder results) and `WayStitcher` (joins line pieces) remain |
| `app/.../catalog/` | `CatalogImporter`, `RoomTrailCatalog`, `TrailCatalogs` (owner of the DB, state flow), `db/` entities, DAO, database |
| `app/.../trails/` | `TrailFinder` (catalog facade, also defines `Found`), `PlaceFinder`, `ElevationClient`, `LocationHelper`, `Http` |
| `app/src/main/assets/catalog/` | The catalog CSV(s) |
| `docs/TRAIL_CATALOG.md` | Architecture write-up of the catalog slice, including the QGIS notes |
| `cleanup-overpass.ps1` | Deletes the removed Overpass files (eight paths listed inside it) |

Core test coverage exists for geo, gpx, live, share, route, osm (Place, WayStitcher) and catalog (about ten files). Watch tests cover the storm detector, sun calculator and formatting. **Claude never saw a test run result for the catalog tests** **[unverified]**.

### 5.2 Data assets (all owned by the owner; none are in the repo except the CSV)

Claude has seen only the two CSV exports. Everything else is described from the owner's brief **[owner]** and **no content was inspected**.

| Asset | Described purpose | What Claude actually knows |
|---|---|---|
| `watrailsraw_v2.gpkg` | The raw, undissolved OpenStreetMap trail segments for Washington (the route network) | Never seen. The owner's brief lists it as the raw source. Presumed to be the geometry source for any future route lines **[inferred]**. |
| `watrailscatalogv22_geometry.gpkg` (uploaded as `wa_trails_catalog_v2_2_geometry.gpkg`) | The dissolved catalog layer with geometry | **Seen and parsed.** EPSG:4326, one MultiLineString per trail, 7,543 features, 1.05 million vertices, 11,640 pieces; ids match the v2.2 CSV exactly. Earlier versions' GeoPackages were never seen. |
| `watrailscatalogv22.csv` / `watrailscatalogv21.csv` | The catalog exports | Seen as the uploads `wa_trails_catalog_v2_2.csv` and `wa_trails_catalog_v2_1.csv` (note the spelling). 7,543 rows each; same names and lengths, different ids. |
| `WATrailCatalog_Benchmark.xlsx` | A benchmark of catalogs against known hikes | **Never seen. Contents unknown.** The in-session evaluation in section 6.2 is separate and used a 33-name list Claude chose. |
| `wa-hiking-catalog-v1.csv` | First catalog (retired) | Seen. 14,305 rows. Columns look like a Geofabrik-style roads layer **[inferred]**. |
| `wa_trails_catalog_v2.csv` | Second catalog (path + bridleway only) | Seen. 6,426 rows. |

### 5.3 Claude-side tooling that is not saved anywhere

The Python evaluation harness used in section 6 (it rebuilt the FTS5 design in SQLite and ran the same lookups against each CSV) lived only in Claude's sandbox. It is simple to recreate from section 3.7, but it **is not a repo asset**. The owner may want a `tools/catalog_eval/` folder; if so, the 33 trail names in 6.2 are the starting list.

### 5.4 Delivered zips, in apply order (rebuild recipe)

`trailhead.zip`, `libs.versions.toml` (single file, gradle/), `build-files-update`, `slice-a-wear`, `vitals-no-ring`, `sunset-clock-fix`, `slice-b-wear`, `exercise-service-fix`, `slice-b-fixes`, `hike-time-label`, `slice-c-wear`, `storm-overlay-fix`, `sync-slice`, `listener-comment-fix`, `app-slice-1`, `app-slice-2`, `map-slice`, `offline-maps-fix`, `offline-download-fix`, `map-fixes`, `routes-slice`, `trails-slice`, `trails-fixes`, `follow-and-basemap`, `trail-catalog`, `catalog-v2`, `catalog-v21`, `trail-preview`, `trail-links`, `trail-detail-page`, `trail-context`. After replaying, delete `ui/map/MapTab.kt`, `ui/map/LiveWatchPanel.kt`, `ui/routes/RoutesTab.kt`, `ui/gear/GearTab.kt`, and run `cleanup-overpass.ps1`. `catalog-v2` swaps in `wa-hiking-catalog-v2.csv`, makes the importer use the newest version per state, and updates the real-data test for v2 (**that test contained a mistake**, see section 10). `catalog-v21` makes **v2.1 the only catalog** (`wa-hiking-catalog-v2.1.csv`), lets version names have a point release, fixes and updates the real-data test for v2.1, and includes `remove-old-catalogs.ps1`. `trails-slice`, `trails-fixes` and `follow-and-basemap` contain the Overpass code that was later removed.

---

## 6. Catalog versions and benchmark baseline

### 6.1 Versions

| | v1 | v2 | v2.1 |
|---|---|---|---|
| Source description | Owner: processed, filtered, cleaned, dissolved Washington network **[owner]**. Columns resemble a roads layer with `fclass` **[inferred]** | Owner: OSM Washington extract, about 2 million lines, filter `highway IN ('path','bridleway') AND name IS NOT NULL`, dissolved by name **[owner]** | Owner described it as the new experiment; its filter was **not stated**. The data contains footway-tagged trails, so footway appears to have been added back **[inferred from data]** |
| Rows / imported | 14,305 / 14,280 | 6,426 / 6,420 | 7,543 / 7,541 |
| Columns | 17 incl. `fclass`, `ref`, `osm_id` | `trail_id, name, search_name, search_lat, search_lon, distance_miles` | same as v2 |
| `fclass` available | Yes (path/footway/track/bridleway) | No (all become "path") | No |
| Flagged hiking by classifier | 6,920 (48%) | 5,821 (91%) | 7,105 (94%) |
| Hidden as road-like | 7,360 | 599 | 436 |
| Duplicate `trail_id` | 0 (one empty id, a junk row) | 1 (id `85`: "Upper Jerry Springer" and "Three Corner Rock Trail") | 0 |
| Exact duplicate names | n/a | 0 | 0 |
| Case-only duplicate names | n/a | 13 | 29 (51 groups after normalising punctuation) |
| Skipped by importer | 25 | 6 (names "4", "#5", "9", "2", "#8", "5") | 2 ("#8", "#5") |
| Status | Retired | Retired (delivered in `catalog-v2.zip`, superseded) | Superseded by v2.2 (same catalog, new ids, lengths still Web Mercator). Shipped in `catalog-v21.zip`. |

### 6.2 Evaluation results (same engine, same rules, run in Claude's sandbox)

Found = top result is the exact name (ignoring the word "trail") or starts with / contains all the typed words. **Two scoring definitions were used during the session; only compare numbers within this table.** The 33-name list is biased toward famous trails and is small; it is not a statistically sound benchmark.

| Measure | v1 | v2 | v2.1 |
|---|---|---|---|
| 33 well-known trails found | 29 | 23 | **30** |
| The eight (Dog Mountain, Three Corner Rock, Rampart Ridge, Lake Serene, Mailbox Peak, Ape Canyon, Spray Park, Kettle Crest North) | 7 found, misses Ape Canyon | 5 found, misses Rampart Ridge, Spray Park, Kettle Crest North | **8 found** |
| Nearby hiking trails within 15 mi: Seattle | 633 | 379 | 621 |
| Mount Rainier NP | 141 | 66 | 146 |
| Vancouver WA / Camas WA | 97 / 117 | 78 / 105 | 94 / 121 |
| Records over 30 miles | 11 | 23 | 26 |
| Records under 0.1 mile | 2,260 | 529 | 680 |
| Dog Mountain Trail length | 2.1 mi | 6.0 | 6.0 |
| Pacific Crest Trail length | 108.7 | 737.0 | 737.0 |
| Skyline Trail length | 31.4 | 38.2 | 45.2 |
| Wonderland Trail length | 0.2 | 0.0 | 125.1 |

**Reading the table below:** the lengths shown for v2 and v2.1 are the Web Mercator values (about 49% too long, see 0.3). True lengths: Pacific Crest Trail 498.6, Wonderland 85.5, Skyline 30.6, Dog Mountain 4.2. The "records over 30 miles" row is therefore overstated for v2 and v2.1. The found-counts and nearby counts are not affected.

The three famous hikes **no** catalog finds by the name people use (Heather-Maple Pass Loop, Lake Crescent Trail, Hoh Rain Forest Trail) exist under other names ("Maple Pass Trail", "Marymere Falls..."/"Mt. Storm King Trail", "Hall of Mosses Trail"/"Spruce Nature Trail"). That is a naming/alias problem, not a coverage gap.

v1 to v2.1: v2.1 loses 288 hiking-flagged names (137 of them `track`, mostly dirt roads with "trail" in the name, for example Old Mullan Road Trail 12.3 mi; 80 footway; 66 path; 5 bridleway) and gains 443 (including Ape Canyon Trail). v2 to v2.1 restores 1,339 names, almost all footway-tagged.

---

## 7. Accepted Decisions (and why)

1. **Starting a hike is a watch-only action.** The exercise session and sensors live on the watch; a phone-initiated start would need a remote-start protocol and was never requested. *Why:* simplicity and battery; the phone only observes and sends PAUSE/RESUME/END.
2. **Raster USGS tiles instead of the brief's vector `.mbtiles`/`.pmtiles`.** *Why:* the USGS National Map tiles are public domain, need no API key and no billing, and work with MapLibre's offline regions. Commercial tile services bill by request and need keys. *Cost:* US only, raster (blurry past native zoom), no vector styling. The owner accepted US-only. Downloadable vector packs remain a possible future path.
3. **Offline areas via MapLibre `OfflineManager`, served through a local loopback style server.** *Why:* the downloader cannot read `asset://` styles (the first attempt showed 0% forever). Cleartext is limited to 127.0.0.1.
4. **Telemetry on `MessageClient`, durable things on `DataClient`.** *Why:* only the latest reading matters live, but pins and the finished package must survive disconnects.
5. **Barometric storm alert is gated by GPS altitude and uses two windows with hysteresis.** *Why:* a pressure drop while climbing is not weather; the brief required "while GPS altitude is stationary or descending", and 1 h / 3 h windows avoid both slow-drift and fast-front misses.
6. **Core logic lives in `:core` as pure Kotlin.** *Why:* Claude cannot compile or run Android, so anything testable must be testable on a plain JVM, and Claude runs Python ports of the maths to check it.
7. **Imperial units; fixed 185 bpm max heart rate.** Owner preference; a Settings placeholder exists for later.
8. **GPX is the interchange format.** Hikes are exported as GPX 1.1 with an `hr` extension; routes are imported as GPX.
9. **Local catalog, never live trail lookup (the owner's directive).** *Why:* live Overpass was unreliable (8.1). A local database is instant, works with no signal (which matters for a hiking app), and costs nothing to run.
10. **Room on the bundled SQLite driver, FTS5 created by hand.** *Why:* Android's built-in SQLite has no FTS5, and Room's own `@Fts4` is a different module. The bundled driver adds a native library to the APK (size cost not measured). The DB is derived data (`fallbackToDestructiveMigration`), rebuilt from the CSV.
11. **Search is layered exact, then fuzzy, then partial, widening only when nothing matched.** *Why:* an early prototype that always widened buried exact matches under loose ones (searching "Dog Mountain Trail" pulled in every "Mountain Trail").
12. **Road-like rows are kept but hidden, not deleted.** *Why:* a nameless-quality judgement by regex will be wrong sometimes; keeping rows lets "Include roads" recover mistakes. In v1, 52% of rows were not hiking trails (forest roads, route codes, street-named footways, city walkways), so an unfiltered Seattle search was mostly sidewalks.
13. **Catalog files are named `<state>-hiking-catalog-<version>.csv` and the newest per state wins.** *Why:* adding Oregon should be dropping in a file, not changing code, and a stale file left in assets must not be re-imported on every launch.
14. **Geocoder is used for coordinates only.** Owner directive. Trails never come from it.
15. **Geometry is a separate, optional table.** *Why:* the search catalog and the route network are different concerns (see 9). Search needs one point and a name; following needs a line.
16. **Trail `distance_miles` is stored as `length_miles`, and the shipped catalog recomputes it from the lines.** *Why:* the exports measured it in Web Mercator, about 49% too long (0.3). It is still a network length (the sum of every piece with the name), not a hike length.
17. **The basic US map is a protected offline pack, downloaded only on unmetered networks.** *Why:* clearing the cache or deleting areas left the Hike screen a blank box; the owner wanted "at least some kind of map around you" for emergencies. Wi-Fi-only avoids spending mobile data unasked.
18. **Maps, tools and lookups must be cancellable and must not run automatically.** Owner feedback: nearby trails must not search on tab open; slow lookups need Cancel.

### 7.1 Decisions stated by the owner whose reasoning was NOT discussed with Claude

These came from the brief for this document. Claude did not see the analysis behind them. The "why" below is Claude's best reconstruction and is **[inferred]**; confirm with the owner before building on it.

- **`route=hiking` relations are not the sole source of trails.** *Observed:* during the Overpass era, every nearby result near the owner's home was a plain named way; no hiking-route relation appeared in any screenshot Claude saw. Relation queries were also the heaviest (relation geometry has to be resolved before distance filtering). *Inferred rationale:* relations exist mainly for long-distance and managed routes and are inconsistently tagged elsewhere, so a catalog built from them alone would miss most local trails.
- **`footway` was reintroduced.** *Observed:* the path+bridleway-only catalog (v2) lost Chirico, Rampart Ridge, Burroughs Mountain, Sourdough Ridge, Gold Creek Pond, Spray Park and Kettle Crest North, and exact lookups fell from 29/33 to 23/33. v2.1 restored them. Many national-park hiking trails are tagged `footway` in OpenStreetMap. Claude recommended adding footway back; the owner then produced v2.1. The owner's actual v2.1 filter was not stated.
- **`track` was removed.** *Observed:* `track` was 6,343 of v1's rows (about 44%), and nearly all of v1's forest-road, logging-road and route-code noise was `track`. v2's stated filter excluded it, and v2.1 still has none. *Cost, measured:* 137 v1 names with hiking-style names were lost, such as Old Mullan Road Trail (12.3 mi) and 4x4 trails. Jeep roads that locals hike are gone.
- **Dissolved trails and raw segments are both preserved.** The brief names a raw GeoPackage and a dissolved GeoPackage. *Inferred rationale:* dissolving by name makes one searchable record per name but destroys connectivity and merges unrelated trails; raw segments keep the network needed for later geometry or routing. Search and routing want different shapes of the same data.
- **Trailheads are supplemental, not authoritative.** Trailheads were never discussed in the history Claude can read. *Inferred rationale:* OpenStreetMap trailhead nodes are sparse and inconsistently tagged, and many hikes start at unmarked junctions or road shoulders, so a trailhead can enrich a trail but cannot define where it starts.

---

## 8. Rejected Approaches (tested and failed, or deliberately not taken)

### 8.1 Live Overpass queries for trail discovery — **failed, removed**

Three slices (`trails-slice`, `trails-fixes`, `follow-and-basemap`) built search, nearby and "follow a trail" on the public Overpass servers. What happened **[observed]**:
- First version: nearby and search sometimes worked, slowly; Follow failed with a generic network error.
- Added: multi-word search, error detail, three mirror servers, retry, cancel, place search, rectangle queries instead of circles, exact-tag-first filters, and fetching a trail's pieces by OSM id.
- Last observed state: **all three servers timed out** on plain searches after a 2 min 19 s wait, one answered HTTP 502, and even the lightest query (fetch four ways by id) failed. Search worked once, then everything failed for over six minutes while the separate place-search service answered instantly.
- Racing requests (asking a second and third server after 8 s) may have **made it worse** by leaving abandoned queries running on the servers **[inferred, untested]**.
- *Lesson:* do not build interactive features on volunteer-run public Overpass instances. Query tuning did not rescue it. The owner then directed a local catalog, and the Overpass code was deleted.

### 8.2 Nominatim as the trail source — **researched, never built**

The plan was: Nominatim name search, with `polygon_geojson` for lines and `dedupe=0` for all pieces. It was dropped when the owner moved to the local catalog. Known limits recorded in research: Nominatim collapses same-named pieces unless `dedupe=0`, is capped at 50 results per request, and its "special phrases" are documented as best-match only, not complete listings. Nominatim remains in use **only** as a geocoder.

### 8.3 Other rejected or deferred items

| Item | Outcome | Why |
|---|---|---|
| Upgrading Gradle to 9.6.0 | Rejected | Broke AGP 8.13.2 |
| Gradle daemon toolchain migration | Skipped by owner | Optional, build already worked |
| Pack-weight calculator (original brief) | **Removed** by owner | Not wanted |
| Vector `.mbtiles`/`.pmtiles` maps (original brief) | Not built | See decision 2 |
| Filtering by `fclass` only to remove roads | Rejected | Mis-hides real trails and keeps street-named footways; name rules plus class are used |
| Showing every search result in one long list | Rejected | 25 shown, rest behind "Show more" |
| Auto-loading nearby trails on tab open | Rejected by owner | Explicit button only |
| Permanent "Include roads" on | Rejected | Default off; roads swamp city results |
| 3D path viewer, social-media image card | **Deferred**, not rejected | Owner marked lower priority |
| R*Tree spatial index | Deferred | Rectangle on a B-tree index takes a few milliseconds at 14k rows; revisit around 100k rows or when lines are searched |
| Trigram tokenizer (substring search) | Deferred | Prefix + fuzzy covered the tested cases |

---

## 9. Lessons learned (do not rediscover)

**Data**
1. **Removing `footway` eliminates many legitimate national-park trails** (Chirico, Rampart Ridge, Burroughs Mountain, Sourdough Ridge, Spray Park, Kettle Crest North, Gold Creek Pond).
2. **`distance_miles` in the exports was a Web Mercator length, about 49% too long**, and even corrected it is the length of every piece sharing the name, not a hike (Dog Mountain Trail: 4.2 mi of lines in 4 pieces). The earlier belief that lengths like "737 mi" came from merging was wrong; it was the projection. Always compute lengths on the ellipsoid, or in a metric CRS.
3. **OpenStreetMap stores trail networks, not user-facing hikes.** A hike like the Heather-Maple Pass Loop is several ways under names like "Maple Pass Trail"; no single record is "the hike", and people search by the hike's popular name.
4. **Search catalogs and route networks are separate concerns.** Search wants one name, one point, one length; following wants lines and connectivity. Do not try to make one table serve both.
5. **Dissolving by exact name across a whole state** (a) merges unrelated trails that share a name into one record with one point, so nearby search can miss a trail near you, (b) adds up the lengths of everything with the name, and (c) splits capitalisation variants ("Upper Falls trail" vs "Upper Falls Trail") into separate records.
6. **About half of a raw named path/track/footway extract is not hiking trails** (forest roads, route codes, street-named footways, city walkways). Some filtering is required; it must keep a trail word as an override.
7. **Dropping `track` also drops some real trails** (old roads people hike, ORV and 4x4 trails). It was the right trade for noise, but it is a trade.
8. Dropping the `fclass` column loses the "Bridle path" label and any class-based filtering.
9. A one-point-per-record catalog cannot answer "which trails pass near me", only "which trails' search point is near me".

**Platform**
10. **Android's built-in SQLite has no FTS5.** Use the bundled driver, and create the virtual table by hand; Room cannot verify queries against it (`@SkipQueryVerification`).
11. **MapLibre's offline downloader cannot read `asset://` styles.** Serve them over local HTTP.
12. **Viewed map tiles live in an ambient cache that survives app restarts and survives deleting an offline pack.** That is why a "deleted" area stays sharp; "Clear map cache" is the remedy.
13. **Health Services can return sentinel values** (altitude `2,147,483,647` was displayed on the watch). Filter altitude and accuracy sentinels; show "--" for implausible values.
14. **Heart-rate permission is `health.READ_HEART_RATE` on API 36**, `BODY_SENSORS` on 35 and below.
15. **Kotlin block comments nest.** Never write `/*` inside a comment.
16. **The shared Overpass servers are unreliable from this phone**; see 8.1.
17. **A zip cannot delete files.** Ship a delete script. Also: a file that is created but not passed to `present_files` is never delivered.
18. **Gradle 9.6.0 breaks AGP 8.13.2**; stay on 9.5.0 until AGP is upgraded.
19. **Keep the Gradle user home out of the project folder**, or `git add .` will fail on lock files.
20. **Estimates in earlier messages were wrong more than once.** Examples: the basic-map size (11 MB, never measured), and the Overpass diagnosis ("queries too heavy") that turned out to be only part of the story. Do not repeat estimates as facts.

---

## 10. Known Problems

**Data / catalog**
- **Trail lines are for display only.** Every trail now has its real lines (as separate pieces) and "Show on map" draws them, but they cannot be followed, ordered, or sent to the watch: that needs a connected network and route building. Many trails look incomplete (Lake Serene is 40 small pieces) because OpenStreetMap names parts of a hike differently.
- **Same-name merging and unreliable search points** (see 0.3): 512 trails have separate clusters (354 of them 10+ miles apart); 600 trails (8%) have a search point more than 0.25 mi from their own lines. Nearby search is wrong for them. The trail preview draws all pieces but zooms only to the cluster nearest the search point.
- **The 25-mile long-trail threshold is a hard line:** Loowit Trail is 24.9 mi in the catalog (the real trail is longer) and so is not treated as long. Eleven trails are 25 mi or more.
- **Lake Serene Trail's lines come in 40 small pieces** (2.9 mi), so its preview may look broken; the named pieces cover only part of the real hike. Many trails will look incomplete because OpenStreetMap names parts of a hike differently.
- **City footway noise returned with `footway`.** v2.1 nearby results in Seattle begin with "Overlook Walk", "Bluff Walk", "Yesler Hillclimb". The classifier hides only names with explicit urban words.
- **No `fclass` column in v2/v2.1**, so every record shows as "Path".
- **29 case-variant duplicate pairs** in v2.1 (51 groups after normalising punctuation).
- **Naming/alias gap:** the popular name of a hike is often not the OSM name (3 of 33 famous trails). No alias table exists.
- **Trailheads are not in the catalog at all.**
- **Classifier accuracy is unmeasured.** It was spot-checked, not scored against labelled data. The benchmark workbook may help, but Claude has not seen it.
- **Lengths in the UI say "x mi long"** and are now true geodesic lengths of all the trail's pieces, but they are still the network length of everything with that name, not a hike distance.

**Code / process**
- **Catalog code was never compiled or tested by Claude.** The owner reports it works. **A mistake shipped in `catalog-v2.zip`:** the real-data test asked for the road name "Forest Road 4400-035", which exists only in v1, so it would have thrown when run. Found and fixed in `catalog-v21.zip`; the test now checks names that exist in v2.1 ("RD 2030", "Tolt Bridge", "NF-65 (abandoned)"), expects 7,400 to 7,700 records and a hiking share of 90 to 98%. **Whenever the catalog file changes, re-verify that test's names and ranges against the new file** (Claude does this with a Python copy of the rules, not with Kotlin).
- **Stale files may linger** in the owner's repo: the eight Overpass files if `cleanup-overpass.ps1` was not run (they still compile), and possibly an old `wear` copy of `BreadcrumbProjector` and its test, plus a `wear` `GpxWriterTest`, left over from moving logic into `:core` **[unverified]**.
- **`compileSdk 36` for the app** was a precaution; not confirmed necessary.
- **Git hygiene** problem in section 2 may still be open.
- **The FTS5 / bundled driver adds a native library** to every build; APK size impact is unmeasured.
- **Place search needs internet and has no cache**, so "Search near a place" fails offline. By-name and GPS-nearby work offline.
- **Public-release blockers (not investigated):** Nominatim and Open-Meteo terms for a distributed app; USGS tile usage at scale; ODbL attribution/share-alike obligations for a shipped derived database. The app currently shows an OpenStreetMap attribution line.

**Product**
- **Route following has never been exercised end to end** (no GPX file; no real route on the phone map or watch breadcrumb).
- **No outdoor test of a full hike is on record.** Battery drain, GPS quality under canopy, sync reliability over a real hike, and storm alert behaviour on real weather are all unmeasured. The storm alert was verified only via the debug trigger.
- **Safety features from the brief are missing:** overdue check-in SMS, emergency contacts, low-battery safe mode. For a safety-oriented hiking app this is a real gap.
- **Max heart rate fixed at 185.**
- **Satellite has no basic offline map.** Offline satellite works only inside downloaded areas.
- **US only.** No Oregon trails exist in the catalog yet, so searches near Portland return only Washington trails across the river.
- **Hike tab "route progress"** (distance remaining, ETA, position on profile) is not built.

---

## 11. Do Not Accidentally Break

These work today (owner-confirmed unless marked) and should be protected.

**Watch**
- The HUD behaviours in 3.6 (no HR rings, HIKE TIME, calories label, paused sunset countdown, sunrise countdown after dark, summary with DONE).
- Permission flow order and the API-36 heart-rate permission.
- Altitude/accuracy sentinel filtering (the 2,147,483,647 bug).
- The storm detector thresholds, GPS-altitude gate, hysteresis, sticky overlay and DISMISS button (`TrailheadStorm` debug trigger).
- The final ENDED telemetry packet before service shutdown.
- Simulated hike default on the emulator.

**Sync**
- Message paths and asset keys in `DataLayerContract` (changing them desynchronises watch and phone builds).
- PAUSE/RESUME/END commands; pins and packages arriving through `DataClient`.
- 15 s lost-contact banner.

**Phone**
- Tab order Trails, Hike, Logbook, Settings; Hike tab no-hike state; Logbook delete with undo; hike rename; detail screen section order.
- Hike map camera restore (`MapViewport`), which fixed the "zooms to the whole planet" bug.
- Offline maps: loopback style server on port 28463 and the 127.0.0.1 cleartext rule; zoom 7 to 15 and the 12,000-tile cap; blue pack outlines; **the protected basic map**, which must survive "Delete all" and "Clear cache"; the offline notice; the background layer in both style files.
- Settings > Map storage buttons.
- GPX import/export and `RouteBuilder` limits (5,000 stored, 500 to the watch), though route following itself is unverified.

**Catalog and search**
- **No live trail lookups, ever**, and no network call in nearby or name search.
- The catalog file naming rule and "newest version per state wins".
- `uid` uniqueness (`<region>:<trail_id>`, suffix on repeats); the CSV is read by header name.
- The three-stage name search order and the "widen only when nothing matched" rule.
- Hiking flag semantics: rows kept, hidden by default, "Include forest roads, streets and city walkways" toggle.
- Nearby default 15 miles, nearest first; coverage message when outside loaded states.
- FTS5 index created on every database open and rebuilt after imports; fallback scan if FTS5 is unavailable.
- Nominatim used for coordinates only, `countrycodes=us`.
- No automatic nearby search on tab open; Cancel on lookups.
- Pinned toolchain in 3.1.

**Trail Preview:** the catalog and geometry files are a version-locked pair (the importer refuses mismatched versions); the preview draws every piece unjoined and zooms to the `fit` box; "Show on map" must keep working for trails without lines (dot only); do not re-add a Follow button on catalog trails until routes exist.

**Trail Detail Page:** it replaces the old dialog and mirrors the Logbook detail flow (Back, back stack of trail pages); saved trails live in `saved-trails.json`, not in the catalog database (which is rebuilt), and are matched by catalog version plus id, else by name and nearness; the long-trail threshold is 25 miles and five connections show by default; connection ordering must never use the trail's own search point.

**Links:** the links file is a third member of the same version-locked set (catalog, geometry, links come from one run of the script, because trail ids are renumbered by every export). Links are junctions only and are computed from the unsimplified lines; keep `trail_links` stored from both sides; keep the optional imports (lines, links) wrapped so they can never take search away.

**Tests:** keep the core tests green, in particular `TrailClassifierTest`, `SearchTextTest`, `FtsQueryTest`, `FuzzyVocabularyTest`, `NameRankerTest`, `CatalogCsvTest`, `PolylineCodecTest`, `WktTest`, `WayStitcherTest`, `PlaceParserTest`.

---

## 12. Future Development Priorities (ranked)

### 1. Stabilise the repo and adopt the best catalog
- **Why it matters:** cheap, and protects everything else. The Gradle-home problem blocks commits; the benchmark shows v2.1 is the best catalog so far.
- **Dependencies:** the owner's repo state; v2.1 file.
- **Risks:** thresholds in `CatalogCsvTest` fail if not updated; importing a new version replaces Washington rows (intended).
- **Expected value:** reliable commits, 30/33 vs 23/33 famous-trail hits, restored national-park trails.
- **Steps:** fix `.gitignore`/Gradle home, commit, tag a restore point; apply `catalog-v21.zip` and run `remove-old-catalogs.ps1` (done by `catalog-v21`, pending the owner applying it); run `cleanup-overpass.ps1`.

### 2. First real outdoor hike with watch and phone
- **Why it matters:** the instrumentation has never been tested outdoors. Battery, GPS under canopy, sync over hours, and storm behaviour are unknown.
- **Dependencies:** a charged watch and a trail. No code needed first.
- **Risks:** may expose battery or foreground-service problems that force rework of recording or sync.
- **Expected value:** very high. It converts "compiles and passes bench tests" into a trustworthy tool, and tells us what to fix before adding features.

### 3. Catalog v3: split same-name trails by connectivity, add aliases and class
- **Why it matters:** nearby search misses same-named trails, lengths are inflated, and popular names are not found. It also gates geometry (priority 4).
- **Dependencies:** the raw segments GeoPackage (`watrailsraw_v2.gpkg`), the owner's QGIS pipeline. Claude can only specify the export; it cannot do QGIS.
- **Risks:** over- or under-splitting; unique `trail_id` discipline; alias coverage will never be complete; changes ids that a geometry file depends on.
- **Expected value:** correct nearby results and realistic lengths; unlocks following.
- **Concrete targets:** unique `trail_id` per connected piece; per-piece search point and length; case-insensitive dedupe; keep `fclass`; an alias list (Maple Pass Trail to Heather-Maple Pass Loop, and so on).

### 4. Route geometry storage and Follow
- **Why it matters:** this is the app's core promise. Without lines, a trail can only be found, not followed, drawn, or sent to the watch.
- **Dependencies:** lines now exist for every trail (Trail Preview). Following needs ordered, connected paths, which needs a noded network and route building (the raw segments), and priority 3 (split same-name trails) so a scattered trail is not one "route".
- **Risks:** file and database size; simplification tolerance; what a "hike" is when the data is a network (open question); heights are 90 m estimates and gain/loss can be badly off.
- **Expected value:** very high; also unlocks route progress (priority 6).

### 5. Safety features: overdue check-in, emergency contacts, low-battery safe mode
- **Why it matters:** in the original brief and in the app's purpose. None exists.
- **Dependencies:** none technical; independent of the catalog.
- **Risks:** SMS permission and background-execution reliability, battery cost, false alarms; legal/UX care around automated emergency messages.
- **Expected value:** high for a hiking safety tool; low visible payoff in day-to-day demos.

### 6. Route progress during a hike (distance remaining, ETA, position on the profile)
- **Why it matters:** part of the original Hike tab spec.
- **Dependencies:** priority 4 (a followed route with a stored line).
- **Risks:** off-trail detection, noisy GPS, loops that revisit the same ground.
- **Expected value:** high once routes can be followed.

### 7. Trailhead integration (supplemental)
- **Why it matters:** hikers search and plan by trailhead and parking.
- **Dependencies:** a trailhead data source (not yet chosen) and a rule for linking trailheads to trails. Treat as enrichment, not as the start of a hike (see 7.1).
- **Risks:** sparse/inconsistent data; wrong links worse than none.
- **Expected value:** medium.

### 8. Oregon (and further states) catalog generation
- **Why it matters:** the owner lives beside the border; Washington-only results near Portland are a visible gap. The importer already supports it by file name.
- **Dependencies:** the same QGIS pipeline and priority 3's improvements; do not scale up v2.1's problems.
- **Risks:** name conflicts across states, border trails, region bounds/coverage messaging, repeating the dissolve-by-name mistake at larger scale.
- **Expected value:** medium-high for this owner; essential for any wider use.

### 9. Offline place lookup and place cache
- **Why it matters:** the only part of discovery that needs internet; hikers are often out of signal.
- **Dependencies:** a gazetteer source (not chosen) or a cache of past lookups.
- **Risks:** data size, licensing.
- **Expected value:** medium.

### 10. Hike generation and route planning
- **Why it matters:** the natural next product step after following.
- **Dependencies:** priorities 3 and 4, plus a connected trail network (the raw GeoPackage) and a definition of "a hike" (loop, out-and-back, point to point).
- **Risks:** large; the data is a network, not hikes; likely unreliable without a good graph. **Explicitly out of scope for now** (owner repeated "no route generation").
- **Expected value:** potentially high, but the least certain item.

### 11. 3D path viewer, social share image, final layout pass
- **Why it matters:** polish and delight; the viewer is in the original brief; the owner plans a final layout shuffle near the end.
- **Dependencies:** hikes with elevation data; a map snapshotter for the share image.
- **Risks:** time sink; 3D rendering on a phone.
- **Expected value:** medium-low until the core loop works.

---

## 13. Open Questions

1. **Route geometry storage:** per-piece or per-dissolved-trail? How is it exported (WKT CSV is built; GeoPackage to polyline?) and at what tolerance? What size budget for APK and DB? Should lines ship with the app or download per region?
2. **What is a "hike"?** OSM gives a network. Is a hike a named trail, a named loop, a user-drawn route, or a generated path? This decides how the catalog, geometry and route progress fit together.
3. **Trailhead integration:** which source? How are trailheads linked to trails? How are parking, access and seasonal closures handled? Confirm the owner's reasoning for "supplemental, not authoritative".
4. **Hike generation and route planning:** in scope ever? If so, on what graph and with what quality bar?
5. **Oregon and other states:** same pipeline? Naming and alias conflicts? How to handle trails that cross state lines? Region bounds and the "not in catalog" message for border areas.
6. **Catalog v3 definition:** exactly what was the v2.1 filter (the owner has not said)? Split rule for same-name trails (connectivity distance)? Are tracks coming back in any form (named, trail-like)?
7. **Benchmark:** what is in `WATrailCatalog_Benchmark.xlsx`, and should it replace Claude's ad hoc 33-name list as the standard? Who labels "is this a hiking trail" for the classifier?
8. **Length display:** show "about", hide, or compute a different number? Is network length ever useful to a hiker?
9. **Aliases:** how are popular hike names mapped to OSM names (hand-built list, usage logging, a curated source)?
10. **Licensing and release:** ODbL share-alike for a shipped derived database, Nominatim/Open-Meteo/USGS terms for a distributed app. Is this app ever distributed beyond the owner?
11. **FTS5 cost:** APK size and any device quirks of the bundled SQLite driver. Is Room 3 worth migrating to?
12. **Default for "Include roads":** is off right for rural areas where forest roads are legitimate hiking routes?
13. **Elevation:** is a 90 m DEM acceptable for gain/loss, or should heights come from a better source or from GPS recordings only?
14. **Which catalog version is actually in the owner's repo right now?** Claude's last copy has only v2.2 and its geometry (after `trail-preview`); until the owner applies that zip and runs `remove-old-catalogs.ps1`, the repo may still hold older files.
15. **Has the catalog test suite passed, and was `compileSdk 36` actually required?** Neither was ever shown to Claude.

---

## 14. Appendix

### 14.1 Status against the original brief

| Brief item | Status |
|---|---|
| Multi-module Gradle project | Done (plus `:core`) |
| Compose + Material 3 both modules | Done |
| MapLibre with offline vector maps | **Changed** to USGS raster with offline regions |
| Health Services on watch | Done |
| Data Layer sync | Done |
| 3D viewer library | **Not built** |
| Watch HUD screens 1 to 3 + SOS | Done (modified by owner feedback) |
| Storm-drop monitor | Done |
| SOS / coordinates screen | Done |
| Phone Tab 1 map with HUD, route, breadcrumb | Done (renamed Hike) |
| Swipe-up live elevation profile with remaining distance/ETA | Profile done; **remaining distance/ETA not built** |
| FABs: centre, layers, waypoint capture | Done |
| Tab 2 routes and offline packs | Done (now inside Trails) |
| Tab 3 logbook + 3D viewer | Logbook done; **3D not built** |
| Tab 4 gear, overdue check-in, safe mode | **Pack weight removed; overdue check-in and safe mode not built** (placeholders) |

### 14.2 Quick commands

```
.\gradlew :core:testDebugUnitTest :wear:assembleDebug :app:assembleDebug
adb shell am start -n com.trailhead.hike/com.trailhead.wear.MainActivity --es debug storm
adb logcat -s TrailCatalog TrailheadStorm TrailheadRoute OfflineMaps
```

### 14.3 What Claude could not see (so do not assume)

- Any QGIS project, the two GeoPackages, or the benchmark workbook.
- The owner's actual repository, build logs from the catalog slice, or test results.
- The owner's v2.1 filter definition.
- Any outdoor-hike result, battery figure, or APK size.
