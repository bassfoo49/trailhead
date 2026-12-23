> **Historical document. Superseded on 2026-12-22.** It describes the first offline-catalog design (v1 files, no trail lines,
> no links, no detail or context pages). For current facts see `../DATASETS.md`, `../ARCHITECTURE.md` and `../DECISIONS.md`.

# Offline trail catalog

Trail discovery runs entirely against a database on the phone. There is no trail query to any server: the
only network calls left in the trail flow are the optional place lookup (coordinates only) and terrain heights
for a route that is being followed.

## 1. Architecture

```
assets/catalog/wa-hiking-catalog-v1.csv      one file per state, from QGIS
        |  first launch / new file version (CatalogImporter)
        v
Room database  trail_catalog.db  (bundled SQLite driver, FTS5)
   trails  --  catalog_regions  --  trail_geometry (optional)  --  trail_fts (FTS5 index of trails)
        ^
        |  RoomTrailCatalog : TrailCatalog          (repository, only implementation)
        |
TrailFinder  (nearby / byName / routeFor)           (what screens call)
        |
TrailsTab  (nearby, near a place, by name, detail)  ---->  Hike map marker (MapFocus)
        |
PlaceFinder (Nominatim) : turns an address or landmark into coordinates, nothing else
```

Layers: `core` holds everything that can be tested without a phone (CSV reading, classification, search text,
FTS queries, ranking, fuzzy matching, geo maths). `app` holds Room, the importer and the screens.

Offline-first: the catalog ships inside the app and is loaded once. Searching never waits on a network.
Expansion: a state is a file. Drop `or-hiking-catalog-v1.csv` into `assets/catalog/` and the next launch imports
it. Nothing in the code names Washington.

## 2. Database schema

```
trails            id INTEGER PK AUTOINCREMENT | uid TEXT UNIQUE ("wa:<trail_id>") | region | trail_id | name
                  search_name | length_miles | search_lat | search_lon | fclass | hiking (0/1) | ref | osm_id
                  indexes: uid (unique), (search_lat, search_lon), region
catalog_regions   region PK | version | trail_count | min_lat | min_lon | max_lat | max_lon | imported_at | geometry_version
trail_geometry    uid PK | polyline (encoded) | points
trail_fts         FTS5(name, search_name)  content='trails', content_rowid='id',
                  tokenize='unicode61 remove_diacritics 2', prefix='2 3 4'
```

CSV to column mapping: `distance_miles` is stored as `length_miles` (in the file it is the trail's length, not a
distance from anyone); `search_lat`, `search_lon`, `fclass`, `ref`, `osm_id`, `trail_id` map directly; `name` is kept;
`search_name` is regenerated (see 6). `fid`, `code`, `oneway`, `maxspeed`, `layer`, `bridge`, `tunnel` and `length`
(the geometry length in degrees) are ignored.

`hiking` is derived at import (see "Roads"): forest roads, streets and city walkways are kept but flagged.

## 3. Kotlin models (core/catalog/TrailRecord.kt)

`TrailRecord` (one trail), `TrailHit` (record + distance + score), `NameSearchResult` (hits + `MatchMode`
EXACT/FUZZY/PARTIAL), `RegionInfo` and `CatalogCoverage` (what the catalog covers), `TrailKind`, and the
`TrailCatalog` interface the screens use. Room entities (`TrailEntity`, `RegionEntity`, `GeometryEntity`) live in
app/catalog/db and are mapped to the models by `RoomTrailCatalog`.

## 4. Room implementation (app/catalog/db)

Room 2.8.4 on `BundledSQLiteDriver`. This matters: Android's built-in SQLite does not include FTS5, and Room's
`@Fts4` annotation is FTS4 only. The bundled driver ships its own SQLite that has FTS5. Room cannot declare an FTS5
table, so `CatalogDatabase` creates it by hand on every open (`CREATE VIRTUAL TABLE IF NOT EXISTS`). Two DAO queries
that touch it use `@SkipQueryVerification`, because Room's compile-time checker cannot see it.

If FTS5 is ever unavailable on a device, the catalog logs it and name search falls back to a plain scan, so
searching still works.

The database is derived data: `fallbackToDestructiveMigration` is on, because it can always be rebuilt from the CSV.

## 5. CSV import (CatalogImporter, core/CatalogCsv)

1. Files in `assets/catalog/` named `<state>-hiking-catalog-<version>.csv` are discovered.
2. Each file whose version is not yet in `catalog_regions` is parsed (quoted fields, BOM, CRLF handled) and its
   state's rows replaced in one transaction, so a failed import leaves the old data.
3. Junk rows (names with fewer than two letters or digits, missing or impossible coordinates) are skipped. A
   repeated `trail_id` gets a suffix instead of overwriting.
4. The FTS5 index is rebuilt once after an import (`INSERT INTO trail_fts(trail_fts) VALUES('rebuild')`).
5. First launch shows "Preparing the offline trail catalog" with progress; later launches are ready at once.

## 6. FTS5

Each trail's `search_name` is generated from its name and reference number: lower case, accents removed,
apostrophes dropped ("Millie's" becomes "millies"), punctuation to spaces, plus short and long forms ("Mt Si" also
indexes "mount"). The index covers `name` and `search_name`; a hit in `name` counts six times a hit in `search_name`
(`bm25(trail_fts, 6.0, 1.0)`). Prefix indexes make partial words fast.

## 7. Radius search (RoomTrailCatalog.nearby, core/GeoSearch)

The index on `(search_lat, search_lon)` narrows to a rectangle around the point (`BETWEEN` on both), then the exact
great-circle distance is computed in Kotlin and anything beyond the radius is dropped. With about 14,000 rows this
takes a few milliseconds. For hundreds of thousands of rows, or when lines are searched, an R*Tree table is the
upgrade; nothing outside `RoomTrailCatalog` would change.

## 8. Nearby trails

Tap "Find trails nearby": GPS fix (or Wi-Fi and mobile network when GPS is unavailable; the card says which was
used and how accurate), then `catalog.nearby(lat, lon, 15 miles)`, nearest first. Each row shows distance from the
user, trail length and kind. If the point is outside the area the catalog covers, the list says so instead of
silently showing nothing.

## 9. Search near a location

"Enter a place": the text goes to `PlaceFinder` (Nominatim, United States only), which returns candidate places with
coordinates. Choosing one runs the same `nearby` search around it. The geocoder is used for the coordinates only.
It needs a connection; searching by name and searching near your GPS position do not.

## 10. Search by trail name

`searchByName` normalises the text, drops filler words ("trail", "loop") from the required words, and queries FTS5 with
every word as a prefix (`"dog"* AND "mou"*`). Only if that finds nothing does it widen, in this order:
1. spelling correction against every word in the catalog (kept in memory, about 8,000 words; "lacamass" finds
   "lacamas"), still requiring every word;
2. any of the words, keeping only trails that match at least half of them. The screen then says "No trail matches
   every word. Showing the closest matches."

Results are ranked in Kotlin (`NameRanker`): exact name first, then coverage of the typed words, shorter names,
hiking trails over roads, and a nudge for nearer trails when a location is known.

## 11. Migration from Overpass (done)

| Was | Now |
|---|---|
| `TrailFinder` ran Overpass queries | `TrailFinder` calls the local catalog |
| `OverpassClient`, `OverpassQueries`, `OverpassParser`, `OsmTrail`, `SearchTerms` | removed (run `cleanup-overpass.ps1`) |
| Follow downloaded a trail's line from OpenStreetMap | Follow uses a line stored in the catalog (none yet, see 14) |
| Trails tab: live search, Follow buttons | Trails tab: same layout; results open a detail card |

Kept: `PlaceFinder` (geocoder), `ElevationClient` (heights for a followed route), `WayStitcher` (joins pieces of a line).

## 12. Code changes

New, core: `core/catalog/*` (11 files) and `core/src/test/.../catalog/*` (10 test files).
New, app: `catalog/db/{Entities,TrailDao,CatalogDatabase}.kt`, `catalog/{CatalogImporter,RoomTrailCatalog,TrailCatalogs}.kt`,
`ui/map/MapFocus.kt`, `assets/catalog/wa-hiking-catalog-v1.csv`.
Changed: `trails/{TrailFinder,PlaceFinder,LocationHelper}.kt`, `ui/trails/TrailsTab.kt`, `ui/TrailheadApp.kt`,
`ui/map/{TrailMapCard,MapViewport}.kt`, `maps/MapOverlays.kt`, and the Gradle files (KSP, Room, bundled SQLite;
`compileSdk` 36 for the app).
Removed: see 11.

## 13. File structure

```
app/src/main/assets/catalog/            wa-hiking-catalog-v1.csv   (add or-hiking-catalog-v1.csv, ...)
app/src/main/kotlin/com/trailhead/app/
    catalog/                            CatalogImporter, RoomTrailCatalog, TrailCatalogs
    catalog/db/                         Entities, TrailDao, CatalogDatabase
    trails/                             TrailFinder (facade), PlaceFinder, ElevationClient, LocationHelper, Http
    ui/trails/                          TrailsTab (+ detail dialog), MyRoutesSection, OfflineMapsSection
    ui/map/                             TrailMapCard, MapFocus
core/src/main/kotlin/com/trailhead/core/catalog/
    TrailRecord, SearchText, FtsQuery, GeoSearch, FuzzyVocabulary, NameRanker, TrailClassifier,
    CsvParser, CatalogCsv, Wkt, PolylineCodec
```

## 14. What the catalog file does and does not contain (findings on wa-hiking-catalog-v1.csv)

14,305 rows, one per distinct name. Measured on your file:

* **Roads and streets.** About half the rows (52%) are not hiking trails: forest roads ("Forest Road 4400-035"),
  road codes ("92-9"), street-named footways ("130th Avenue Northeast") and city walkways ("Harbor Steps"). They are
  kept, flagged `hiking = 0`, and hidden by default. The switch "Include forest roads, streets and city walkways"
  shows them. Without this a search in Seattle is mostly sidewalks.
* **One point per name.** Because the file is dissolved by name across the whole state, a name used in several
  places ("Skyline Trail", "Lake Trail") is one record with one representative point and the total length of all of
  them. Nearby search can miss a trail that shares its name with one elsewhere, and its length can be inflated.
  Better export: dissolve by name, then split into separate pieces that are not connected (QGIS: Dissolve, then
  Multipart to singleparts, then merge parts within about 300 m), so each real trail gets its own `trail_id`, point
  and length. The importer already supports several records with the same name.
* **Gaps.** "Ape Canyon Trail" is not in the file ("Ape Cave Trail" is). Worth checking in QGIS whether it is
  missing from the OpenStreetMap extract or was lost in filtering.
* **No lines.** The file has no geometry, so a trail can be found and shown on the map as a marker, but not followed.

### Adding lines (so Follow works)

Export a second file with the same QGIS layer: `wa-hiking-geometry-v1.csv`, columns `trail_id` and `wkt`, where
`wkt` is the expression `geom_to_wkt(simplify($geometry, 0.00003), 6)` (about 3 m). Put it in `assets/catalog/`.
The app imports it in the background after the catalog is ready, joins the pieces, stores them as encoded
polylines, and the detail card switches to "Follow route". To keep the file small, export only the rows you want
followable (for example `fclass` in path, footway, bridleway, or names containing "trail").
