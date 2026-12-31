# Trailhead: Decisions

Architectural memory. Each entry: **Decision / Reasoning / Consequences**. "Owner" decisions should not be reversed without asking. Entries marked *(inferred)* have reasoning reconstructed by Claude that the owner has not confirmed. Append new decisions; if one is replaced, mark it superseded instead of deleting it.

## Product

### D-01 Three surfaces: Trails = discovery, Hike = current or planned route, Logbook = history (owner)
- **Reasoning:** possibility, present and past need different screens and different data.
- **Consequences:** exploring never changes the current route. The only crossing is "Show on map". Saved trails live under Trails.

### D-02 A trail is not a hike (owner and design)
- **Reasoning:** a catalog record is every piece of line with one name: no start, end or order, possibly several places or hundreds of miles.
- **Consequences:** "Trail network length"; no hike distances from the catalog; no automatic paths; long and scattered trails get special handling.

### D-03 Catalog and Logbook stay separate
- **Reasoning:** the catalog is rebuildable reference data with unstable ids; recordings are irreplaceable personal history.
- **Consequences:** catalog in a database that may be dropped; user data in files. User data copies what it needs from the catalog.

### D-04 Recorded hikes may become preferred routes (owner direction, not built)
- **Reasoning:** a walked track is ordered, continuous and proven.
- **Consequences:** routes need a recorded source type; the Logbook entry is copied, never altered.

### D-05 Discovery before planning: Trail In Context before Add To Hike (owner)
- **Reasoning:** without seeing how trails relate, Add To Hike is a list of names.
- **Consequences:** Add To Hike will be a selection step inside the context view.

### D-06 Do not wait for a perfect catalog (owner)
- **Reasoning:** discovery value now beats another data project.
- **Consequences:** catalog v3 (same-name splitting) is not a prerequisite; known leakage is documented.

## Data and catalog

### D-07 Local catalog; never a live trail lookup (owner)
- **Reasoning:** live Overpass queries on public servers timed out repeatedly and failed; a local database is instant, free and works without signal.
- **Consequences:** data is as fresh as the last export. Only coordinates for typed places come from Nominatim. Superseded: the Overpass slices (code removed). Researched and dropped: Nominatim as a trail source.

### D-08 Room on bundled SQLite with a hand-made FTS5 index
- **Reasoning:** Android's SQLite lacks FTS5.
- **Consequences:** a native library in the APK; database is derived, so no migrations.

### D-09 Search widens only when nothing matched: exact, then fuzzy, then partial
- **Reasoning:** always widening buried exact matches.
- **Consequences:** keep this order.

### D-10 Road-like records are hidden, not deleted
- **Reasoning:** name rules will sometimes be wrong.
- **Consequences:** "Include forest roads, streets and city walkways" reveals them; the switch also governs the context view.

### D-11 Dissolved catalog for search; raw segments as the future source of truth (owner agreed)
- **Reasoning:** dissolving by name gives one searchable record but destroys connectivity and merges unrelated trails.
- **Consequences:** routing must be built from unsimplified raw segments, not from the catalog.

### D-12 Trailheads are supplemental, not authoritative *(inferred)*
- **Reasoning:** trailhead data is sparse and many hikes start elsewhere.
- **Consequences:** no feature may require one.

### D-13 Version-locked file set; trail ids are unstable
- **Reasoning:** each export renumbers ids.
- **Consequences:** catalog, geometry and links are generated together and imported only when versions match; newest catalog per state wins; saved trails match by version and id, else by name and nearness.

### D-14 Lengths are recomputed from the geometry
- **Reasoning:** the exports measured in Web Mercator (about 49% too long).
- **Consequences:** the script replaces `distance_miles` and keeps the original. Fix the export some day.

### D-15 trail_links are junctions only (owner)
- **Reasoning:** a shared point is how OpenStreetMap states a connection. Names and closeness are guesses.
- **Consequences:** only junctions drive connections and future planning. Near misses and name families are information only. Computed from unsimplified lines; stored from both sides.

## Trail experience

### D-16 Trail Preview draws every piece, unjoined
- **Reasoning:** pieces are unordered; joining would invent trail.
- **Consequences:** previews can look broken (Lake Serene: 40 pieces). Catalog trails have no "Follow" button.

### D-17 Trail Detail Page replaces the dialog (owner)
- **Reasoning:** room to explain a trail, consistent with the Logbook's detail flow.
- **Consequences:** back stack of trail pages; wording "Trail network length"; **25 miles** is the long-trail threshold (Loowit Trail at 24.9 falls just under); five connections shown, then "Show all"; saved trails in `saved-trails.json`.

### D-18 Trail In Context keeps relationships visible (owner)
- **Reasoning:** "What can I do from here?" needs the neighbouring trails, not one line on grey.
- **Consequences:** four roles: selected, direct, second ring, nearby. Roles from junctions only. Nearby is dimmed and says "no mapped junction".

### D-19 Include the second ring (owner)
- **Reasoning:** Three Corner Rock reaches the PCT only through its North trail.
- **Consequences:** two steps, never more; capped at 12 (nearby at 40).

### D-20 Selection preserves context; navigation is explicit (owner)
- **Reasoning:** opening a neighbour used to make the original trail vanish.
- **Consequences:** tap highlights; "Open page" navigates, anchored on the shared junction. Connects to rows select first.

### D-21 Flat drawing before a map (owner)
- **Reasoning:** smaller, offline, no second map; tests whether the relationships are useful.
- **Consequences:** no terrain; `TrailContext` is renderer-independent so a map can replace the canvas.

### D-22 Window and anchor rules (owner approved)
- **Reasoning:** a 500-mile trail has no useful centre, and its search point is meaningless.
- **Consequences:** 1 mile margin (Wider/Closer 1, 2, 4); long trails and trails over 10 miles across use a junction anchor (arrived-through, else nearest to the place or phone), else an overview. "Show on map" unchanged.

## Devices, maps and process

### D-23 A hike starts on the watch only
- **Reasoning:** sensors and session live there.
- **Consequences:** the phone observes and can pause, resume, end.

### D-24 Latest-value data by message, durable data by data items
- **Reasoning:** only the newest telemetry matters; pins and finished hikes must survive dropouts.
- **Consequences:** contract lives in `:core`; watch and phone builds must match.

### D-25 Storm alert needs a pressure drop while not climbing
- **Reasoning:** climbing lowers pressure too.
- **Consequences:** 1 h and 3 h windows with GPS altitude gate; thresholds 1.5 and 2.5 hPa.

### D-26 USGS raster tiles, US only; protected basic map (owner accepted)
- **Reasoning:** public domain, no key, no billing, works offline. A blank map is dangerous.
- **Consequences:** blurry past native zoom; the basic US pack survives "Delete all" and downloads only on unmetered networks.

### D-27 Nothing slow runs by itself; lookups can be cancelled (owner)
- **Consequences:** no automatic nearby search on opening the tab.

### D-28 Logic in `:core`; zips for delivery; say what is unverified
- **Reasoning:** Claude cannot build Android.
- **Consequences:** testable logic stays pure Kotlin; expected errors are reported back by the owner; deletions need scripts.

### D-29 Imperial units, GPX interchange, fixed 185 bpm maximum (owner preference)
- **Consequences:** a settings option is possible later.

## Added 2026-12-23

### D-30 An urban word alone does not hide a record that joins a hiking trail
- **Reasoning:** "bridge", "exit", "escalator" also name trail features. A shared junction with a trail that is hiking by name is evidence; editing the word list would unhide road bridges.
- **Consequences:** `ConnectorRule`, applied when links are imported (35 records). Unconnected ones stay hidden. Known false positive: indoor "Hitchcock Bridge". These records also appear in search.

### D-31 A scattered trail is framed where the user is looking
- **Reasoning:** one name can cover places 140 miles apart.
- **Consequences:** nearest place to the junction arrived through, else to the searched place or phone, else the stored box. Long trails still anchor on the junction. Search distances still use one point per record.

### D-32 Segment network is separate from the search catalog (owner approved pilot)
- **Reasoning:** hikes are built from paths between junctions, including unnamed paths and roads that search should not show.
- **Consequences:** junctions, segments and name membership built from raw OSM with way and node ids; planned hikes keep their own geometry; unknown access or condition is recorded as unknown.

### D-33 Connection is not permission or condition (owner)
- **Reasoning:** an old path or forest road can be mapped and connected but closed or unsuitable.
- **Consequences:** access and condition are separate fields with their source; owner reports are kept apart from OSM tags.

**Owner's actual Three Corner Rock hike (the acceptance case):** Rock Creek Pass parking, south on the Pacific Crest Trail, west on Three Corner Rock - North, then forest road CG1500A to the summit. The older approach on the other side is, as the owner understands it, no longer maintained or open. There is no "Rock Creek Pass Trail".

## Added 2026-12-24 (statewide network)

Recorded from the owner's 2026-12-24 brief. **Status** says what exists. Related earlier entries: D-02 (catalog trails separate from planned hikes), D-32 (segment network, own geometry), D-33 (access and condition).

### D-34 Routing uses individual OSM path segments; a planned route keeps its own geometry and travel direction (owner)
- **Reasoning:** hikes are chosen path by path; segment ids are not stable across OSM edits.
- **Consequences:** a saved route never depends on segment or way ids alone. **Status:** segments exist (2A); no route builder.

### D-35 Shared OSM nodes establish connectivity (owner)
- **Reasoning:** as D-15, applied to the network. Crossings and near misses are not connections.
- **Consequences:** a way is split where it is shared; gaps stay gaps. **Status:** implemented in 2A and 2C.

### D-36 Supplemental connectors stay separate from the primary network (owner)
- **Reasoning:** the extraction rules and database stay reproducible; each addition stays visible and reversible.
- **Consequences:** separate connector database, combined in memory. **Status:** one connector (2C).
- **Update 2026-12-25 (Milestone 3A Decision 7):** the separation stays, as a separate table inside each state's runtime database. A separate database combined in memory remains how the 2C experiment works, but is no longer the planned phone design. Not built.

### D-37 No automatic statewide inclusion of excluded parking aisles or roads (owner)
- **Reasoning:** connection is not permission (D-33).
- **Consequences:** each connector is chosen and checked individually.

### D-38 A user may explicitly override a connectivity warning to add a disconnected segment (owner)
- **Consequences:** warn, offer "Add Anyway", never invent a path. **Status:** approved design only; not authorized to build.

### D-39 Disconnected route geometry stays visibly separate (owner)
- **Consequences:** no line is drawn or measured across a gap, on phone or watch. **Status:** not built.

### D-40 Automatic connector creation and OSM correction are deferred (owner)
- **Status:** not built.

Access restrictions and uncertainty are preserved (D-33; implemented as `access_status` in 2A). Recorded GPX tracks may eventually be reused as routes (extends D-04; not built).

## Removed or rejected
Pack-weight calculator (removed by owner). Vector tile packs (not needed yet). Gradle 9.6.0 (broke the build). Listing every search result at once. Stitching preview pieces into one line. Live Overpass and Nominatim trail lookups (D-07).


### Milestone 3A architecture approvals (2026-12-25; design only)

**Numbering note:** Milestone 3A Decisions 1–6 are separate from historical D-01 through D-40. None of the Milestone 3A approvals authorizes implementation.

#### Prior Milestone 3A Decisions 1–3 (owner approved before this review)
- **1, Washington on Android:** use the complete statewide routing SQLite database, without loading it all into RAM; installation and updates remain open. (Later approved in Decision 8.)
- **2, disconnected route sections:** retain flat SavedRoute points and add `sectionStarts` with backward-compatible defaults; drawing, measurement, GPX, and watch consumers must honor boundaries. Not built.
- **3, geometry and provenance:** preserve authoritative saved geometry plus ordered OSM segment references; network updates must never silently change saved routes. Exact contract remains open.

#### Milestone 3A Decision 4: integrated R-tree per state (owner approved)
- **Decision:** each state can have its own self-contained SQLite routing database with an integrated R-tree geographic index. Washington first; Oregon later. Keep the validated original as a recovery baseline and create a newly verified indexed runtime copy.
- **Reasoning:** efficient bounded geographic lookup with low working-memory requirements, without a separate index file to synchronize.
- **Consequences:** index not yet built; R-tree availability, integer-key mapping, size, speed, installation and updates require validation (the installation and update design is Decision 8). Connector layering was open at this approval (D-36); Decision 7 later resolved it.

#### Milestone 3A Decision 5: unified Trails discovery and planning map (owner approved)
- **Decision:** retain Catalog v2.2 for search/discovery and use the detailed OSM network for planning. Replace the gray Trail In Context sketch with an embedded, expandable MapLibre map inside Trails. Browse and Plan share that map; Hike remains for following and recording.
- **Reasoning:** preserve fast catalog discovery and avoid unnecessary screen changes or expensive catalog-to-segment matching.
- **Consequences:** catalog geometry is a non-authoritative guide, not route geometry; different OSM snapshots may coexist with provenance tracked. Routing-network queries activate in Plan mode, not ordinary browsing. This partially supersedes D-05 and D-21; D-18's context roles remain relevant.

#### Milestone 3A Decision 6: connection-aware segment selection (owner approved)
- **Decision:** at suitable zoom, show bounded nearby OSM segments, emphasize the selected route and valid continuations at its active endpoint, and permit switching the active end. Other segments remain selectable. Ambiguous taps require explicit choice. Travel direction, loops, repeated segments, Undo, and access/direction warnings are part of the approved interaction design.
- **Reasoning:** guide connected route building without hiding disconnected choices or overwhelming the map.
- **Consequences:** a disconnected selection uses D-38's **Add Anyway** warning and D-39's separate-section geometry. Catalog lines are faint and non-selectable while planning. Numeric zoom, feature, cache and tap limits require device measurements. Precise first-segment direction, earlier-route touch behavior, access prompts and foot-oneway policy remain to be resolved before implementation.

#### Historical decisions clarified (not deleted)
- **D-01:** the enduring separation is Trails = discovery **and planning**, Hike = following/recording, Logbook = history. Existing Show on map is legacy behavior, not the intended planning flow.
- **D-05:** discovery-before-planning still applies; the planned Add To Hike selection inside the flat context view is superseded by Plan mode on the Trails map.
- **D-11 / D-15 / D-32:** catalog junction links remain discovery context; authoritative route adjacency uses shared nodes in the detailed OSM network, not dissolved catalog geometry.
- **D-21:** the flat drawing was a first step and remains implemented; the approved replacement is MapLibre within Trails.
- **D-36:** the separate connector layer was a proof-of-concept design whose fit with the self-contained state database was unresolved at Decisions 4 to 6. **Resolved by Decision 7:** logically separate table in the same runtime database.
- **D-38 / D-39:** Add Anyway and visibly separate disconnected sections remain approved and unimplemented.

#### Milestone 3A Decision 7: supplemental connector integration (owner approved 2026-12-25)
- **Decision:**
  1. Connectors are stored in a logically separate table within each state's self-contained runtime SQLite database.
  2. The original validated OSM database is preserved unchanged.
  3. Each connector is individually reviewed and approved before inclusion. Excluded roads are never included automatically statewide.
  4. Approved but unverified connectors may appear in Plan mode with distinct styling, clear identification and an explicit selection warning.
  5. Access restrictions and uncertainty are preserved. Unknown access never implies legal permission or safety. Explicitly prohibited access must not appear as an ordinary selectable continuation; its override policy is unresolved. *(Resolved later by Decision 10.)*
  6. Connectivity across primary and supplemental segments uses shared OSM nodes, not proximity or the original `component_id` values.
  7. Mid-segment joins stay unsupported pending a separate decision.
  8. SavedRoute provenance records connector identity, source information and layer.
  9. Adding, removing or modifying connectors requires a newly validated runtime database version with its own checksum.
  10. Saved route geometry stays authoritative and unaffected by later connector changes.
- **Reasoning:** one file per state (Decision 4) while each addition stays visible and reversible (D-36, D-37).
- **Consequences:** design only, not built. The 2C connector table lacks several fields Plan mode needs (name, surface, foot one-way, conditional access, lifecycle). The one existing connector (way 1030598406, access unknown) is a proof of concept; this decision does not approve it for inclusion.

#### Milestone 3A Decision 8: routing-database installation, updates and rollback (owner approved 2026-12-25)
- **Decision:** separate, manual, versioned installation with temporary rollback.
  1. The app is installed without the routing database. A prepared database is initially transferred from a computer by USB; other delivery methods are deferred.
  2. The indexed runtime database, with its R-tree and approved connector layer, is built and fully validated on the computer. The original verified database and its backups are preserved.
  3. It is imported through Android's system file picker and streamed into app-private storage, separate from saved routes and hikes. It is never read whole into RAM.
  4. Before activation the app checks a trusted manifest and identity: size, SHA-256, schema compatibility and a basic spatial query.
  5. A new version is staged and activated atomically. An interrupted or failed import leaves the active version usable. The database is not replaced during a planning session.
  6. One previous version is kept until the new one passes validation after an app restart, then deleted automatically when no planning or hiking session is active. No permanent or time-limited copy is kept on the phone. Older builds are archived on the computer.
  7. Each state is managed independently. A missing or incompatible database disables only features that need the network; catalog search, Hike and Logbook remain available.
  8. Database changes never modify SavedRoute or Logbook data.
- **Clarifications (owner approved):**
  - **Rollback:** the app reverts to the retained version if the new one fails to open, lacks required tables or indexes, or fails the post-restart compatibility or spatial test before cleanup. An unrelated app crash alone does not show the database is bad. The old version is never deleted before successful validation. After deletion there is no automatic rollback; recovery is a manual reimport from the computer archive. The owner accepts this to save phone storage.
  - **One update at a time:** only one pending update per state. It is completed, rolled back or otherwise resolved before another starts.
  - **Transferred file:** the copy in shared storage is outside Trailhead's control. After a successful import the app says it can be deleted manually; it does not delete it or assume permission to.
- **Reasoning:** keeps the app small, needs no server, and protects a working version during an update without keeping two copies permanently.
- **Consequences:** design only, not built. An update temporarily needs space for more than one copy. Uninstalling the app removes the imported database.
- **Unresolved:** R-tree support on Android, manifest format, storage margin, interruption and restart tests, performance thresholds.

#### Milestone 3A Decision 9: partial segments (owner approved 2026-12-25)
- **Decision:** a planned route may start, end or turn around partway along a junction-to-junction segment.
  1. The segment's existing mapped geometry is trimmed at the chosen position. No straight-line connectors are invented and the routing database is not modified.
  2. The route keeps the segment's identity, travel direction and the portion used, alongside its own authoritative trimmed geometry.
  3. Planned distance counts only the portions actually used.
  4. Out-and-back travel and repeated traversal are supported, under the existing section-boundary, access and direction policies.
  5. Starting, ending or reversing mid-segment creates no network junction. Different segments still connect only at shared OSM nodes.
- **Alternatives:** whole segments only was rejected as too inaccurate for real starts and turnarounds. Joining at arbitrary mid-segment points was deferred as unnecessary complexity.
- **Consequences:** design only, not built. Serialization types and UI controls are still to be designed. Mid-segment joins between separate ways remain unsupported and open (Decision 7).
- **Clarification (owner approved), effect on Decision 6:** a mid-segment endpoint is not a network junction. From it the user may stop, backtrack along the same segment, or continue along that segment toward one of its existing ends. Another segment is a connected continuation only through an actual shared OSM node; otherwise the **Add Anyway** disconnected-section warning applies. No connecting geometry is invented.
- **Owner's caveat:** accepted for the initial architecture and may be revisited if it causes practical problems. That is not authorization to add mid-segment joins.

#### Milestone 3A Decision 10: explicit prohibited-access override (owner approved 2026-12-25)
- **Decision:** the same policy applies to primary OSM segments and supplemental connectors.
  1. Unknown, restricted and explicitly prohibited pedestrian access are distinguished. Unknown is not permission.
  2. Prohibited segments are never offered as ordinary recommended continuations.
  3. Including one takes a separate, prominent access warning and an affirmative action such as **Include Prohibited Segment**. An ordinary tap or generic warning is not enough.
  4. The prohibited status stays visibly marked during planning and following, and is kept in SavedRoute provenance. The override is an acknowledgment, not evidence of permission or safety.
  5. Connectivity and access are checked separately. A prohibited segment that is also disconnected needs both this acknowledgment and **Add Anyway**, and stays a visibly separate section.
  6. OSM tags are not rewritten, excluded roads are not admitted automatically, and approving a connector does not verify pedestrian access.
- **Consequences:** design only, not built. Resolves the override question left open in Decision 7. Wording, visual treatment and the confirmation interaction are still to be reviewed.

#### Milestone 3A Decision 11: prohibited portions on the watch (owner approved 2026-12-25)
*Status 2026-12-25: **deferred / superseded for current scope** by the watch scope decision below. Kept for history.*

- **Decision:** the watch shows an initial warning and also marks prohibited portions on its breadcrumb map.
  1. A clear warning appears when a route containing prohibited portions is activated for following.
  2. Those portions are distinguished by a line pattern or symbol as well as color.
  3. The phone prepares and sends the access ranges or boundaries. The watch works offline and without the routing database.
  4. Route simplification preserves the boundaries; a prohibited portion is never silently shifted or erased.
  5. Warnings are informational. They do not establish permission or safety, and are not precise on-trail restriction detection.
  6. GPS recording, existing watch safety features and Hike and Logbook behavior do not depend on these warnings.
- **Reasoning:** Decision 10 requires the mark during following; a single warning would not show where the portion is.
- **Consequences:** design only, not built. Extends Decision 10 and interacts with section breaks (Decision 2, D-39). The current `WatchRoute` is a flat coordinate list with neither breaks nor access ranges. The watch's decoder ignores unknown fields, so an older watch app would show such a route without them.
- **Unresolved:** payload format, range encoding, simplification method, mixed phone and watch versions, presentation and device testing.

#### Milestone 3A Decision 12: block incompatible watch routes (owner approved 2026-12-25)
*Status 2026-12-25: **deferred** by the watch scope decision below; not needed while planned routes are not sent to the watch. Its safety rationale applies to any reintroduction.*

- **Decision:**
  1. Before sending a route, the phone determines whether the connected watch app supports what the route requires, including section breaks (`sectionStarts`), prohibited-access markings and the payload format.
  2. A route needing an unsupported feature is not transferred. The phone explains why and prompts for a watch app update.
  3. Ordinary routes still sync. Both apps need not be updated together for a compatible route.
  4. Unknown or unreported capability is not treated as support; only routes needing new features are blocked.
  5. A blocked transfer says whether a previously active route remains on the watch and never implies the new one was installed.
  6. GPS recording, watch safety features, saved routes and Logbook do not depend on route compatibility.
- **Reasoning:** an older watch could silently draw nonexistent connections or hide restrictions. Sending with a warning and override was rejected.
- **Consequences:** design only, not built. Closes the older-watch risk noted in Decision 11. Today `RouteSync.send` checks no watch capability, and its success means accepted for delivery, not installed on the watch.
- **Unresolved:** capability negotiation, payload versioning, delayed delivery, mixed-version behavior and device tests.

#### Milestone 3A watch scope decision: defer planned-route breadcrumbs (owner approved 2026-12-25)
- **Decision:** the phone's Hike map is the primary place to view and follow a planned route. The watch remains a GPS recorder and hiking and safety instrument.
- **Approved future watch Screen 3:**
  1. Shows the recorded track actually walked, not a planned-route line.
  2. Shows **Estimated Progress**: distance walked divided by planned distance, capped at 100%.
  3. Keeps Pause/Resume and End Hike as they behave now.
  4. Shows **Progress unavailable** when planned distance is missing, zero or invalid.
  5. Progress is a rough distance estimate, not route position or arrival confirmation. Detours and backtracking may inflate it; the owner accepts this. Route-based progress is a possible later enhancement needing GPS-to-route matching.
- **Retained:** GPS and exercise recording, health metrics, storm alerts, SOS, other safety functions and hike sync. Recording needs no phone connection or planned route.
- **Effect on earlier decisions:** Decision 11's watch warning and marked breadcrumb, and Decision 12's compatibility gate, are deferred. Decision 10's phone warnings and markings remain. Saved geometry, section breaks, provenance and catalog/network separation are unchanged; watch drawing is no longer a current consumer of section breaks. The previously proposed stale-route question is not approved.
- **Current behavior (unchanged):** following a route still sends it to the watch, and Screen 3 draws it dashed with the recorded track. No progress percentage exists. No working code is removed without a separately approved plan.
- **Legacy risk:** until that sync is changed, a route with section breaks or prohibited portions must not be sent as a flat line, and a previously sent route can remain on the watch.
- **Unresolved** (transfer and disconnected progress were later settled by Decision 14): layout and readability, legacy routes, device and battery testing.

#### Milestone 3A Decision 14: send planned distance to the watch (owner approved 2026-12-25)
- **Decision:**
  1. When Follow is selected, the phone sends once a small payload with the planned distance and a route or hike identifier, with no planned-route geometry.
  2. The watch stores it and shows **Estimated Progress** = min(100%, recorded distance / planned distance x 100) on Screen 3, also when disconnected.
  3. The value is tied to the correct planned hike and cleared when that hike ends or is invalidated. A previous value is never silently reused.
  4. A missing, zero, invalid or stale value shows **Progress unavailable**.
  5. Accepted for delivery is distinguished from confirmed applied on the watch; success is not claimed before the watch acknowledges.
  6. GPS recording, health and safety features, SOS, storm alerts and the recorded-track breadcrumb do not depend on this sync.
- **Consequences:** design only, not built. A distance estimate, not route position; detours can inflate it. Today the watch route payload (`WatchRoute`) already includes `totalDistanceM` along with geometry, and no progress is shown.
- **Note:** number 13 is unused; the earlier proposed Decision 13 was not approved.

**Implementation:** The owner has authorized implementation to begin in a new session, starting with a small first slice within the approved architecture; no code has changed.

### Milestone 3A implementation record (2026-12-26)
The owner authorized the first slice, then told Claude to divide the work and build the approved designs. Built through `c9cfad0`. Earlier "design only, not built" notes are kept as history.

**Owner approved during implementation**
- The `SegmentRef` provenance fields as proposed.
- GPX import keeps track segments joined.

**Claude's choices, used in the code and not separately approved**
- Watch progress: a distance stays until unfollowed, replaced or used by a hike; a second hike needs Follow again; Follow during a hike applies to it; route geometry is still sent for ordinary routes.
- `firstPoint` and `lastPoint` added to `SegmentRef` to mark prohibited stretches.
- Restricted and discouraged paths ask for confirmation; dialog wording.
- Database: unsigned JSON manifest, two files picked together, 256 MB margin, runtime schema 2.
- Junction snap within 10 m when trimming; planner zoom 13.
- Full-screen planner as an interim step toward Decision 5.

**Fix slice (2026-12-26).** The owner asked for the "needs fixing or finishing" list to be addressed. Claude's choices, not separately approved: a hike is assumed running for 24 h after the phone last heard from it; 50 undo states; planner embedded in the Trails list with a full-screen option, opening full screen from a trail page; Gradle user-home folders untracked but left in history.

### Milestone 3B decisions (2026-12-26)

**Owner**
- Remove the previous database version after successful post-restart validation, when idle (no fixed delay wanted).
- Required import storage is calculated from the file size, with a safety margin.
- Keep the 50-step Undo limit and the confirmations for restricted and discouraged paths.
- Route editing asks Save Original or Save Copy, default Copy. Imported GPX routes are view-and-follow only for now.
- Search shows 5 results, then 5 more; Clear removes results and keeps the search text. Keep the road switch.
- Back: without a hike, other tabs return to Trails and Trails exits; during a hike, Hike takes that role. Leaving never stops recording.
- Route groups are deferred. The test connector is postponed. The repository stays public for now.

**Claude's figures and choices, not separately approved**
- Tap margin 6 dp. Margin is the larger of 100 MB or a tenth of the file. A 24 h fallback applies only if a hike end is never received.
- Editing requires the rebuilt line to match the saved one within 2 m.

### Stage 1 decisions (2026-12-28 to 2026-12-30)

**Owner**
- Keep every accepted GPS point; no thinning of the saved hike. Keep the roughly 5 s point rule.
- Force the journal to storage every 30 s at all battery levels.
- Battery life matters more than saving the last few minutes in a sudden power loss; accept the roughly 3 minute screen-off delivery delay.
- No buffer flush on pin drop or pause, and no periodic flush. A low-battery flush may be investigated; it is not approved.
- Keep 5 s heart-rate delivery, provisionally, pending longer battery tests.
- Defer elevation correction and keep raw readings. A fixed 20 m jump threshold is not adequate.
- Shared data structures and recovery rules across watch and phone; device-specific storage is fine.
- Move phone-only recording ahead of Safety and Preferences settings.

**Claude's choices, not separately approved**
- Journal as checksummed JSON lines; one package at hike end, no chunks.
- Discard asks for a second confirmation (the design said hold to confirm).
- After a watch restart, partial save only.

**Note on D-25:** the altitude gate needs GPS height. The tested watch supplied none with location readings, so the alert cannot be relied on. `ABSOLUTE_ELEVATION` is recorded on track points but deliberately not fed to the detector, because it has followed pressure and could read a falling pressure as a climb.
