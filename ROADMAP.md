# Trailhead: Roadmap

Updated 2026-12-30. Order reflects **value to hiking against risk**, the owner's preference for focused milestones and discussion before consequential changes, and the newly agreed priority for phone-only recording. This is a planning update, **not implementation authorization**. Earlier roadmap entries are retained below; historical verification statuses have not been silently upgraded.

## Completed / previously reported

| Milestone | Notes |
| --- | --- |
| Watch HUD, Health Services recording, storm alert, SOS | Core instrument; storm alert exists but is **not reliable for safety** on the tested watch pending altitude-source redesign. |
| Watch and phone sync, live Hike tab, Logbook, sharing | Record and review loop. |
| USGS maps, offline areas, basic US map | Owner confirmed offline works. |
| GPX import and route following | Built; real-route verification remains open. |
| Offline trail catalog (replaced live Overpass) | Search by name, nearby, near a place. |
| Catalog v2.1, then v2.2 with geometry | Existing catalog milestones. |
| Trail Preview | Real lines on the Hike map. |
| Trail links (junction data) | Foundation for connections. |
| Trail Detail Page and saved trails | “What is this trail?” |
| Milestone 1: OSM download and validation | Complete. |
| Milestone 2A: statewide network | Complete. |
| Milestone 2C: Stevens Pass connector | Proof of concept only. |
| Milestone 3A build: watch progress, section breaks, database import, Plan mode, warnings, partial segments, trail page map, connector table | Pushed; device checks incomplete (PROJECT_STATE.md section 2). |
| Fix slice: plan persistence and undo, route flags, planner inside Trails, database cleanup during hikes | Build passed; phone checks pending. |

## Current: recording reliability and stabilization

### Stage 1: Watch track durability and full-resolution recording

**Planned code is pushed (`844fa24`); acceptance is not finished.** Slices and commits are in PROJECT_STATE.md section 2. Claude has not compiled the app; build and device results are the owner's.

**Device evidence:** restart then partial save, app crash then rejoin, late arrival with pins kept apart, journal-failure warning, about 5 s point spacing, and full heart-rate coverage with 5 s delivery have been seen working.

**Still open before Stage 1 acceptance:**
- One hike of an hour or more: battery, delivery delay, gaps, pins, heart rate.
- Phone absent for a whole hike; duplicate and deleted-hike delivery; force stop; low storage.
- Route-following, SOS, GPX and Logbook regression pass.
- Matched battery comparison before treating 5 s heart-rate delivery as final; remove its diagnostic logging.

**Known limits (accepted or deferred):**
- Up to about 3 minutes can be lost on sudden power loss or restart (accepted for battery life).
- Elevation and gain are not trustworthy. Correction is deferred; raw readings are kept.
- **The storm alert must not be relied on for safety.**
- The phone map and elevation profile still draw across gaps.

**Possible, not approved:** a buffer flush at low battery, after a read-only check that it delivers held points on this watch. Not wanted: flushing on pin drop or pause, or on a timer.

### Other existing stabilization items
- **Milestone 3B: physical validation and stabilization.** Batches 1 and 2, layout moves, route editing and My routes button changes are pushed; phone checks pending.
- **Milestone 2B:** conditional geographic validation pass; closure undecided.
- **Step 1 fixes:** phone verification not on record.
- **Backups:** owner confirms independent PBF and SQLite backups; copied-file locations and hashes not recorded.

## Next major capability: phone-only recording (moved earlier)

**New priority decision:** Design phone-only recording **concurrently with final Stage 1 testing or immediately afterward**, and consider implementing the minimal feature after essential Stage 1 durability/data-integrity fixes. It no longer needs to wait until Safety Settings and Preferences Settings are finished. Claude must inspect the current repository and propose the smallest safe implementation before code authorization.

**Minimum viable capability:** A user can start, pause, resume, end, recover and save a full-resolution GPS hike **on the phone alone**, even if no watch is paired, present or powered on. Use existing Hike/Logbook/GPX and route-following workflows where compatible. Track time, distance and available elevation with uncertainty; optional steps/barometer only on devices that actually support them; no assumed heart rate. Work offline and with screen locked, subject to documented Android limits.

**Architectural principle:** Share compatible hike data structures, identity, gap/recovery rules and saved-hike semantics across devices, while allowing **device-specific local persistence**. Do not force identical watch/phone storage or rewrite the current watch journal without evidence.

**Separate later enhancements (not part of phone-only MVP):**
1. Manual watch-to-phone and phone-to-watch recording handoff, with one hike ID, ordered source transitions and no double-counted distance.
2. Optional simultaneous phone GPS backup while the watch records, to reduce risk from watch failure or delayed Health Services delivery. Compare battery use and GPS accuracy first; neither recorder should depend on the other.
3. Automatic fallback on watch failure/disconnection, only after reliability, consent and battery tradeoffs are tested.

**Acceptance:** Phone-only hike works without watch pairing, survives supported interruption/recovery paths, saves one complete Logbook entry, preserves raw track and gaps, and does not regress watch recording. Device testing required.

**Reuse from Stage 1:** journal format, replay, safe import, pending-item handling, GPX and distance code in `:core`. New work: a phone recording service, statistics and screens.

## Safety Settings and Preferences Settings

- **Safety:** overdue check-in, emergency contacts, pre-hike trip plan, SMS escalation and low-battery behavior remain important. Design direction discussed; automatic sending/calling requires platform-feasibility and reliability validation. Phone-led escalation must remain independent of watch and hike recorder, with honest offline/delivery states. **Not authorized for implementation in this roadmap update.**
- **Preferences:** planned; detailed scope and priority to be reviewed after essential recording reliability work. No requirement to finish Preferences before phone-only recording.
- Storm-alert altitude source is a **separate safety design task**. Do not present current storm detection as dependable.

## Battery monitoring and optimization (cross-cutting)

Short owner readings so far: 38% to 33% over 9 minutes, and 84% to 82% and 84% to 81% over two separate hikes of about 10 minutes. None isolates Trailhead's use or gives a reliable hourly rate. A read-only investigation is proposed (owner-held plan, not in this repository).

**No battery optimizations approved yet.** Preserve GPS detail, durable recording and safety features while measuring. Distinguish sensor sampling from app processing, display refresh, journal writing and phone transmission.

## Trail discovery, planning and map enhancements (future)

| Item | Purpose and dependency |
| --- | --- |
| Planning-map point-of-interest filters | Independently toggle campsites, waterfalls, viewpoints, water sources, trailheads, parking, restrooms and similar OSM-derived features; show missing/uncertain data honestly. Consider saved filter presets later. |
| Map types | Evaluate standard, topographic/terrain and satellite choices with offline availability, storage and licensing in mind; prioritize useful offline maps. |
| Trail detail card metadata | Add available distance, elevation, difficulty/class, surface, access, trail connections and other trustworthy OSM attributes; distinguish unknown from verified. |
| App optimization | Measure and improve startup, map rendering, database queries, memory, storage, battery and synchronization; address measurable regressions throughout development. |
| Route groups | Deferred until route editing is stable. |
| App beautification | Improve visual consistency, navigation, typography, colors, icons and map usability; avoid major redesign during unstable recording work. |
| Loop hints and “trail systems near me” | Links provide signals (67 closed rings; 145 of 635 small systems contain a cycle), but same-name splitting and validation needed. |
| Catalog v3 | Split same-name trails, stable IDs, correct lengths, trail class, aliases; owner says do when it becomes a blocker, not as a blanket prerequisite. |
| Elevation for planned routes | Network database currently carries none. |
| Route progress, ETA, off-route alert | Depends on routes worth following. |
| Recorded hikes as preferred routes | Use full-resolution recorded geometry rather than thinning; a walked line may be better than catalog geometry. |
| Elevation gain, destinations, trailheads | Needs reliable source data and validation. |
| Oregon | Separate self-contained state routing database with its own R-tree; cross-state routing deferred. |

## Still open from Milestone 3A
- Test connector postponed by owner; review criteria for any other connectors.
- One shared Browse and Plan map; trail page map remains separate from planner.
- Tune zoom, feature and tap limits on phone.
- Mid-segment joins, earlier-route touch behavior, foot one-way policy (currently note only).
- Watch warnings and compatibility gate (Decisions 11 and 12, deferred).

## Deferred (decided, not forgotten)

| Item | Reason |
| --- | --- |
| Navigation and turn guidance | Needs routing first. |
| Loop hints during Trail In Context | Owner: after milestone. |
| “Save map of this area” from discovery | Offline maps already exist; keep milestones focused. |
| 3D path viewer, social image card, major layout polish | Lower priority; modest UI improvements can happen incrementally. |
| Map zoom/pan in flat view, labels on lines | Map version expected to cover it. |
| Vector map packs | Raster USGS sufficient for now; US-only previously accepted. |
| Public release | Service terms and ODbL obligations unreviewed. |

## Cheap improvements worth slotting in
- Capture owner's QGIS export steps in `DATASETS.md`.
- Commit a small reference checker for data rules (expected values currently only in Kotlin tests).
- Show trail class once the export provides it.

## Roadmap governance
- **Confirmed implementation is not the same as device-verified reliability.** Keep evidence, assumptions, approvals and pending tests distinct.
- New priorities and architecture ideas are **planning decisions only**. Claude remains the primary coding assistant; obtain read-only code review and explicit approval before changing scope.
- Update `PROJECT_STATE.md`, `ARCHITECTURE.md`, and other Recovery Kit files after owner-reviewed milestones, keeping commit references accurate.
