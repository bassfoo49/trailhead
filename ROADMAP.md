# Trailhead: Roadmap

Updated 2026-12-26. Order reflects **value to hiking against risk**, and the owner's preference for focused milestones with discussion first.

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
| Milestone 3A build: watch progress, section breaks, database import, Plan mode, warnings, partial segments, trail page map, connector table | Pushed; device checks incomplete (PROJECT_STATE.md section 2) |
| Fix slice: plan persistence and undo, route flags, planner inside Trails, database cleanup during hikes | Build passed; phone checks pending |

## Current
- **Milestone 3B: physical validation and stabilization.** Batches 1 and 2, layout moves, route editing and the My routes button changes are pushed; phone checks are pending.
- Remaining feedback items: Safety settings (design first), Preferences, route groups (later).
- **Milestone 2B:** conditional geographic validation pass; closure remains undecided.
- **Step 1 fixes:** phone verification not on record.
- **Backups:** owner confirms independent PBF and SQLite backups; copied-file locations and hashes are not recorded.

## Still open from Milestone 3A
- Test connector: postponed by the owner. Review criteria for any others.
- One shared Browse and Plan map: the trail page map is still separate from the planner.
- Tune zoom, feature and tap limits on the phone.
- Mid-segment joins, earlier-route touch behavior, foot one-way policy (today a note only).
- Watch warnings and compatibility gate (Decisions 11 and 12, deferred).

## Future

| Item | Why, and what it depends on |
|---|---|
| Loop hints and "trail systems near me" | Strong discovery signals available from links (67 trails are closed rings; 145 of 635 small systems contain a cycle). Needs same-name splitting to be trustworthy; cycle results need checking first |
| Catalog v3: split same-name trails, stable ids, correct lengths, trail class, aliases | Fixes wrong "nearby", leaking connections and duplicates. Owner: not a prerequisite, do it when it gets in the way |
| Elevation for planned routes | The network database carries none |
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
