# Trailhead: Datasets

Every dataset the project has, had, or expects. Figures were checked on 2026-12-22 unless noted.
Sections 10 and 11 (added 2026-12-24) are from the pipeline documents and were not checked against the files.

> ## Trail ids are NOT stable across exports
> `trail_id` is a row number that QGIS assigns on each export. The same trail gets a different id next time, and an old id may then belong to a **different** trail. None of v2.2's ids match v2.1's.
> - Never join files from different exports.
> - Never store a bare trail id in user data; keep name, point and catalog version too.
> - The importer refuses geometry or links whose version differs from the catalog's.

## Overview

```
OpenStreetMap -> owner's QGIS work -> two source exports
   wa_trails_catalog_v2_2.csv  +  wa_trails_catalog_v2_2_geometry.gpkg
                      |  tools/prepare_trail_geometry.py
                      v
   catalog CSV  +  geometry CSV  +  links CSV        (in app assets)
                      |  CatalogImporter, on the phone
                      v
   trail_catalog.db  (derived, rebuildable)          user data (files, never rebuilt)
```

The source exports are sometimes written `watrailscatalogv22.csv` in conversation; the real file names have underscores, as above.

## 1. Source catalog export: `wa_trails_catalog_v2_2.csv`

- **Purpose:** the list of trails; input to the script. **Held by the owner, not in the repository.**
- **Size:** 7,543 rows, 606,498 bytes. SHA-256 `507f2653cd257c212cc8e9faa50aa12e85738117f7ee12cc69e708a28825fcab`
- **Fields:** `name`, `trail_id`, `search_name` (lower-case form), `search_lat`, `search_lon` (one point per trail), `distance_miles`.
- **Relationships:** `trail_id` matches the GeoPackage of the **same export**.
- **Regeneration:** the owner's QGIS process (dissolve OpenStreetMap ways by name). The exact QGIS steps are **not recorded anywhere Claude has seen**; capturing them is a roadmap item.
- **Known limitations:** `distance_miles` was measured in Web Mercator and is about **49% too long** (the script recomputes it). `search_lat/lon` looks like a centroid, often off the trail. No `fclass` column.

## 2. Source geometry: `wa_trails_catalog_v2_2_geometry.gpkg`

- **Purpose:** the real lines. **Held by the owner, not in the repository.**
- **Size:** 21,954,560 bytes. SHA-256 `dbbd8390a1ba2db8f4c8b153235309c592919ad4b6479c8c02e84d6c3846a64c`
- **Format:** one layer of the same name, 7,543 features, one MultiLineString each, EPSG:4326.
- **Fields:** `fid, geom, osm_id, name, highway, waterway, aerialway, barrier, man_made, railway, z_order, other_tags, trail_id, search_name, search_lat, search_lon, distance_miles`. The script uses `geom` and `trail_id`.
- **Relationships:** the same dissolved layer as the CSV. About 1.05 million vertices.
- **Regeneration:** exported with the CSV.
- **Known limitations:** dissolving by name merges unrelated places (512 trails fall in 2+ clusters; 354 are 10+ miles apart) and loses the separate ways' tags.

## 3. Shipped assets: `app/src/main/assets/catalog/`

**Regenerate all three together** (Python 3, standard library only, about 11 s):

```
python3 tools/prepare_trail_geometry.py \
  --catalog wa_trails_catalog_v2_2.csv --gpkg wa_trails_catalog_v2_2_geometry.gpkg \
  --region wa --version v2.2 --out app/src/main/assets/catalog
```

File names follow `<state>-hiking-<catalog|geometry|links>-<version>.csv`. The newest catalog version per state wins.

| File | Rows | Bytes | SHA-256 |
|---|---|---|---|
| `wa-hiking-catalog-v2.2.csv` | 7,543 | 575,838 | `cce0accf0048e1687ef02f26dbbd1d42c2efa3a672a9409315f4241e0b78ecb0` |
| `wa-hiking-geometry-v2.2.csv` | 7,543 | 1,930,436 | `85979fb3f6d66f90947b5a404e335a92eee87d993666eac560228343b6e6f4ad` |
| `wa-hiking-links-v2.2.csv` | 7,317 | 312,546 | `8ea6820575b909b7dc645cdbcaee11499f9b2c837ccd10da87b3647f0cb5d9b4` |

(Hashes assume unchanged line endings. Git on Windows may convert them to CRLF, which changes size and hash without changing content.)

### 3.1 Catalog CSV

- **Fields:** `name, trail_id, search_name, search_lat, search_lon, distance_miles, distance_miles_original`
- `distance_miles` is the recomputed great-circle length of **all** pieces; the original export value is kept for reference.
- **Import:** read by header name. Rows with junk names are skipped (2 rows, so 7,541 trails). The app's id is `uid = <region>:<trail_id>`. A **hiking flag** is computed at import by `TrailClassifier`; road-like rows are kept but hidden.
- **Limitations:** a record is a name, not a hike. Spelling duplicates remain. No trailheads, elevation or type.

### 3.2 Geometry CSV

- **Fields:** `trail_id, polylines, points, fit_s, fit_w, fit_n, fit_e, clusters, spread_mi`
- `polylines`: encoded polylines (precision 1e-5), one per piece, space-separated, **unordered and unjoined**.
- `fit_*`: box around the **cluster nearest the search point**, used for zoom and for the context view's area query.
- `clusters`, `spread_mi`: how many separate places the pieces fall in, and the largest distance between them.
- **Processing:** simplified to about 3 m (at most 12,000 points per trail); clusters use a cell of 0.0025 degrees (about 250 m).
- **Limitations:** simplified lines may have lost junction vertices, so **never derive topology from this file**. The box covers only one cluster.

### 3.3 Links CSV (`trail_links`)

- **Purpose:** which trails actually meet, and where.
- **Fields:** `trail_a, trail_b` (numeric, `a < b`), `kind` (always `junction`), `lat, lon`, `shared` (number of shared points at that place).
- **Generation:** from the **original, unsimplified** lines. Two catalog trails are linked where they share a vertex with identical coordinates, which is how OpenStreetMap joins ways. Shared points within a few hundred metres are one place. A large `shared` value means the trails run together. Trails with junk names are excluded.
- **Figures:** 7,317 places, 6,983 pairs; 5,802 trails (77%) meet at least one other; Pacific Crest Trail 182 neighbours, Boundary Trail 59, Klickitat Trail 0.
- **Not included, on purpose:** near misses and name families. They may be shown later as information, but must never drive connections.
- **Limitations:** misses connections the map data does not join (bridges, road crossings, gaps). Same-name merging creates false long-range chains. Roads are not a routing layer: two trails joined only by a road are not linked unless that road is itself a catalog record.

## 4. The phone database: `trail_catalog.db` (schema version 4)

| Table | Holds |
|---|---|
| `trails` | Catalog records with `uid`, hiking flag, search point |
| `catalog_regions` | Loaded states with catalog, geometry and links versions |
| `trail_geometry` | Lines, zoom box, clusters, spread |
| `trail_links` | Each meeting stored from **both** trails' sides |
| `trail_fts` | FTS5 name index, created by hand (bundled SQLite) |

Derived data: rebuilt from the assets when the schema or file version changes. **Never put user data here.**

## 5. User data (app private storage; not in the repository; not rebuildable)

| Path | Holds |
|---|---|
| `files/hikes/`, `files/hikes-trash/` | Recorded hikes and undo area |
| `files/photos/` | Trailhead and waypoint photos |
| `files/routes/` | Imported routes |
| `files/saved-trails.json` | Saved trails: name, point, state, catalog version, id |
| `files/pending-hike.json` | Pins and photos added on the phone during a running hike, attached when the watch's finished hike arrives |

Offline map areas are held by MapLibre's offline storage. Uninstalling the app loses all of this; there is no backup feature.

## 6. Retired catalog versions

| Version | Rows | What it taught |
|---|---|---|
| v1 | 14,305 | All path types including `track`: about half were roads and city walkways |
| v2 | 6,426 | Without `footway`, many national-park trails vanished (23 of 33 famous trails found) |
| v2.1 | 7,543 | `footway` back, `track` out: 30 of 33 found. Trail names identical to v2.2, which added the geometry |

Retired CSVs are not shipped. `remove-old-catalogs.ps1` deletes stale copies.

## 7. Map and service data (not stored in the repository)

- **USGS National Map** topo and imagery tiles (public domain, US only). Basic US pack zoom 0 to 6; offline areas zoom 7 to 15, at most 12,000 tiles per layer.
- **Nominatim** (coordinates for a typed place) and **Open-Meteo** (elevation for imported routes). Their terms, and OpenStreetMap's ODbL obligations for a derived database, have **not been reviewed** for any public release.

## 8. Future and unseen datasets

| Dataset | Status | Purpose and notes |
|---|---|---|
| `watrailsraw_v2.gpkg` (about 16,434 raw segments) | Owner-held; **never seen by Claude** | Intended **source of truth** for routing: separate ways with tags, before dissolving |
| Noded routing network | Not built | Nodes and edges from unsimplified raw segments, for paths, distances, routes. Keep tracks and roads here, out of search |
| `WATrailCatalog_Benchmark.xlsx` | Owner-held; never seen | Scoring catalog versions and the classifier |
| Trail systems, loop flags | Not built | Precomputed from links after same-name splitting |
| Trailheads | Not built | Supplemental only, never authoritative |
| Elevation / destinations | Not built | Needed to judge how interesting a hike is |
| Oregon catalog | Not built | Drop-in files named `or-hiking-*-<version>.csv` |
| Alias names | Not built | Popular names that differ from map names |

**For any future export, ask for:** correct geodesic lengths, a stable id (for example built from OpenStreetMap ids), the `highway` class, and the raw segments.

## 9. Raw data needed for the segment pilot (requested 2026-12-23)

**Superseded 2026-12-24:** milestone 2A extracted the whole state from a Geofabrik PBF (section 10), so this request is closed. `watrailsraw_v2.gpkg` was not the source and is no longer required for the network. The text below is kept for history.

`watrailsraw_v2.gpkg` has not been seen. Either provide it for inspection, or export raw OSM XML (`.osm`), which keeps way and node ids. Keep the raw extracts in `data/source/`. Areas (south, west, north, east): Lacamas 45.585,-122.440,45.640,-122.370; Three Corner Rock 45.690,-122.110,45.800,-121.980.

## 10. Washington source PBF

| Item | Value |
|---|---|
| Source | Geofabrik Washington extract of OpenStreetMap, ODbL 1.0 |
| File | `washington-261222.osm.pbf` (snapshot 2026-12-22) |
| SHA-256 | `04238fae2ba9beead035d8aa8d83da3a37d795abcc66208886cfaf92ecaebb71` (from `stevens_pass.json`) |
| Stored | Not in Git. Where the owner's copy is: **not recorded** |
| Replacement | Geofabrik may drop dated files. `latest` is a different dataset with different results |

## 11. Network databases (generated; never commit)

| File | Content | Checksum and location |
|---|---|---|
| `wa-trail-network.sqlite` | Statewide network, schema version 1 (tables: `meta`, `way`, `node`, `segment`, `issue`, `connector_candidate`; see NETWORK.md). About 607 MB | SHA-256 `073f0222cbda14c8724f8fa7316b1138251e322a7fde0a3ed3d5b024387f29ef`. GitHub artifact `wa-trail-network` (14 days); local copy **not confirmed** |
| `out/connector.sqlite` | Way 1030598406 only, split at node 9499973902 | Built by `build_connector.py`; checksum not recorded |

Segment ids are stable only for the same input and pipeline, never across OSM edits.

## 12. Runtime routing database (generated; never commit)

Made from the verified network database, which is only read and copied:

```
cd tools\osm_pipeline
python build_runtime.py "<wa-trail-network.sqlite>" --state WA --version <new-version> --out "<folder outside the repository>"
```

Output: `wa-routing-<version>.sqlite` and `.manifest.json`. A new version name is required each time.

- Runtime schema 2 adds `segment_key`, `segment_rtree` (R-tree) and `connector`; `meta` gains `runtime_schema_version`, `state`, `database_version`. The app also accepts schema 1.
- Manifest format 1: state, version, schema, size, SHA-256, segment and connector counts, a spatial probe.
- Connectors are included only with `--connector connector.sqlite --approve <way_id>`.
- The owner's imported build was made 2026-12-26; its hash is not recorded here.
- On the phone: app-private no-backup storage, `routing/WA/`. Uninstalling removes it.
