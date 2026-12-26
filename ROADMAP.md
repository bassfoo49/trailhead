# Trailhead: Roadmap

Updated 2026-12-25. Order reflects **value to hiking against risk**, and the owner's preference for focused milestones with discussion first.

## Completed

| Milestone | Notes |
|---|---|
| Watch HUD, Health Services recording, storm alert, SOS | Core instrument |
| Watch and phone sync, live Hike tab, Logbook, sharing | Record and review loop |
| USGS maps, offline areas, basic US map | Owner confirmed offline works |
| GPX import and route following | Built; untested with a real route |
| Offline trail catalog (replaced live Overpass) | Search by name, nearby, near a place |
| Catalog v2.1, then v2.2 with geometry | |
| Trail Preview | Real lines on the Hike map |
| Trail links (junction data) | Foundation for everything about connections |
| Trail Detail Page and saved trails | "What is this trail?" |
| Milestone 1: OSM download and validation | Complete |
| Milestone 2A: statewide network | Complete |
| Milestone 2C: Stevens Pass connector | Proof of concept only |

## Current
- **Milestone 3A: architecture review, design only.** Decisions 1–7 are approved by the owner; none of the new routing/map features is implemented or authorized for implementation. See ARCHITECTURE.md section 6.2 and DECISIONS.md's Milestone 3A entries.
- **Milestone 2B:** conditional geographic validation pass; closure remains undecided.
- **Recovery Kit preservation:** the five Recovery Kit files, DECISIONS.md and ROADMAP.md were reconciled for Milestone 3A and approved for commit on 2026-12-25.
- **Step 1 fixes:** phone verification not on record.
- **Backups:** owner confirms independent PBF and SQLite backups; copied-file locations and hashes are not recorded.

## Approved Milestone 3A architecture (not built)
1. Full Washington SQLite routing database on Android; no whole-database RAM load.
2. SavedRoute flat points plus explicit `sectionStarts` for disconnected sections, with compatibility across phone, GPX and watch.
3. Saved geometry plus OSM segment provenance, with geometry authoritative.
4. Integrated SQLite R-tree in a self-contained database per state; Washington first, Oregon future.
5. Catalog **v2.2** for discovery, detailed OSM network for planning; replace the flat Trails context sketch with an embedded, expandable MapLibre map, sharing Browse and Plan modes. Hike is for following/recording.
6. Connection-aware Plan mode: zoom-bounded nearby segments, highlighted active-end continuations, ambiguous-tap choice, direction/reverse, loops, Undo, access warnings, and disconnected **Add Anyway** with visibly separate sections.
7. Reviewed supplemental connectors in a separate table inside each state's runtime database; unverified ones distinctly styled with warnings; validated original unchanged.

## Next architectural decisions (not implementation authorization)
1. **Proposed Decision 8:** Android database installation, integrity verification, updates and rollback without changing saved routes.
2. Decide partial-segment starts/ends, connector review criteria, prohibited-access override, mid-segment joins, and interaction policies (first direction, active-end behavior, foot-oneway and access prompts).
3. Validate R-tree support and key design; measure query speed, storage, RAM, zoom/feature limits and rendering on actual data/devices.
4. Review GPX/phone/watch section-break compatibility and physically test following before relying on planned routes.

**Implementation sequence is not approved.** Preserve existing catalog, Hike, Wear OS and Logbook behavior. The earlier two-area segment pilot remains superseded by statewide Milestone 2A.

## Future

| Item | Why, and what it depends on |
|---|---|
| Loop hints and "trail systems near me" | Strong discovery signals available from links (67 trails are closed rings; 145 of 635 small systems contain a cycle). Needs same-name splitting to be trustworthy; cycle results need checking first |
| Catalog v3: split same-name trails, stable ids, correct lengths, trail class, aliases | Fixes wrong "nearby", leaking connections and duplicates. Owner: not a prerequisite, do it when it gets in the way |
| Map-based context view | **Approved (Decision 5), not built.** Adds terrain. Reuses `TrailContext` |
| Route building and distances | **Approved architecture, not built**; requires section-aware SavedRoute and Android network integration. |
| Route progress, ETA, off-route alert | Needs routes worth following |
| Recorded hikes as preferred routes | A walked line beats map lines (ARCHITECTURE section 3) |
| **Safety:** overdue check-in, emergency contacts, low-battery safe mode | In the original brief and still missing. Deserves to move up once real hikes start |
| Elevation gain, destinations, trailheads | What makes a hike interesting; needs new data |
| Oregon | Future separate self-contained state routing database with its own R-tree; cross-state routing deferred. |

## Deferred (decided, not forgotten)

| Item | Reason |
|---|---|
| Navigation and turn guidance | Needs routing first |
| Loop hints (during Trail In Context) | Owner: after the milestone |
| "Save map of this area" from discovery | Offline maps already exist; keep milestones focused |
| 3D path viewer, social image card, layout polish | Lower value |
| Map zoom/pan in the flat view, labels on lines | The map version will cover it |
| Vector map packs | Raster USGS is free and sufficient; US only was accepted |
| Public release | Service terms and ODbL obligations unreviewed |

## Cheap improvements worth slotting in

- Capture the owner's QGIS export steps in DATASETS.md.
- Commit a small reference checker for data rules (today the expected values live only in the Kotlin tests).
- Show the trail class, once the export provides it.
