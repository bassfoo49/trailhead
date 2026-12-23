# Trailhead: Roadmap

Updated 2026-12-22. Order reflects **value to hiking against risk**, and the owner's preference for focused milestones with discussion first.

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

## Current

**Step 1 fixes** (built, needs phone verification) and **Step 2, segment network pilot** (data only; waiting for raw OSM data). *Why:* Lacamas showed that whole named trails cannot be chosen from; a map built first would still highlight a whole name.

## Next (in order)

1. Verify Step 1 on the phone.
2. Segment pilot: extraction script, two datasets, validation report.
3. Discovery map in the Trails tab with tappable segments.
4. Hike builder: ordered segments saved as a `SavedRoute`.
5. A real GPX on the Hike tab and watch, and a real outdoor hike, before step 4 is relied on.

## Future

| Item | Why, and what it depends on |
|---|---|
| Loop hints and "trail systems near me" | Strong discovery signals available from links (67 trails are closed rings; 145 of 635 small systems contain a cycle). Needs same-name splitting to be trustworthy; cycle results need checking first |
| Catalog v3: split same-name trails, stable ids, correct lengths, trail class, aliases | Fixes wrong "nearby", leaking connections and duplicates. Owner: not a prerequisite, do it when it gets in the way |
| Map-based context view | Adds terrain. Reuses `TrailContext`; only the renderer changes |
| Route building and distances | Needs a noded network from raw segments, not the simplified lines |
| Route progress, ETA, off-route alert | Needs routes worth following |
| Recorded hikes as preferred routes | A walked line beats map lines (ARCHITECTURE section 3) |
| **Safety:** overdue check-in, emergency contacts, low-battery safe mode | In the original brief and still missing. Deserves to move up once real hikes start |
| Elevation gain, destinations, trailheads | What makes a hike interesting; needs new data |
| Oregon | Mostly a data export plus testing |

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
