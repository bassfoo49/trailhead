# Trail In Context: design specification (V1, flat drawing)

Status: **approved and implemented** (delivery `trail-context`; awaiting phone verification). Numbers were corrected after the reference builder was written (see section 5b). Written after the Trail Detail Page was tested on a phone. Product model: **Trails = discovery, Hike = current or planned route, Logbook = completed hikes.** This spec keeps that separation.

## 1. Why this milestone

The Trail Detail Page answers "what is this trail?" (name, trail network length, pieces, connections, shape). It does not answer "what can I do from here?". Its sketch draws one trail on a blank background, so:

- connected trails cannot be judged (they are only names in a list);
- neighbouring context is missing;
- tapping a connected trail replaces the page, and the original trail disappears.

Round Lake Loop and Three Corner Rock both show it. The useful information is the **relationship** between Three Corner Rock Trail, Three Corner Rock Trail-North and the Pacific Crest Trail, and no single-trail drawing can show that. This milestone replaces the sketch with a **flat contextual drawing** that keeps the selected trail, the trails it connects to, trails one step further, and nearby unconnected lines on screen together. It moves the page a little from "trail discovery" toward "hike discovery" without building a hike.

## 2. Decisions already taken (owner)

| # | Decision |
|---|---|
| 1 | Discovery lives in the Trails tab. Hike and Logbook keep their roles. |
| 2 | Show **nearby but unconnected** lines, visually different (dimmed). |
| 3 | Include a **second ring**: trails connected to a directly connected trail. |
| 4 | **Selecting a connected trail preserves the context**; it does not replace the view. |
| 5 | **Show on map is unchanged** (opens the Hike tab with the page trail's lines, as today). |
| 6 | **Loop hints are deferred.** |
| 7 | **Flat drawing first**; a map-based version comes later. |
| 8 | Splitting same-name trails (catalog v3) is **not** a prerequisite. |
| 9 | "Save map of this area" is **not** part of this milestone. |
| 10 | Not in scope: Add To Hike, routing, navigation, trailheads, distance totals. |

## 3. What the user sees

The page keeps its header, facts card, notes, buttons and Connects to list. **The sketch card is replaced by a Context card**, containing, top to bottom:

1. **The drawing** (about 240 dp high), north always up, with a scale bar and a north arrow.
2. **A legend** of coloured chips, one per drawn trail, in this order: the page trail, directly connected trails, second-ring trails, then one grey chip "N other trails nearby". Tapping a chip selects that trail.
3. **A focus card**, shown when something is selected, with the selected trail's name, its trail network length, and its **relationship** in plain words (see 6), plus an **Open page** button.
4. **A view control**: "Wider" and "Closer" (see 5).

### Layers and styling

Meaning must not depend on colour alone, so each role also differs in line style.

| Role | Meaning | Style |
|---|---|---|
| **Selected** (the page trail, or the trail the user taps) | What is being looked at | Strongest: magenta (the Hike map's preview colour), thick, white edge |
| **Direct** | Shares a mapped junction with the page trail | Secondary highlight: teal, medium, solid |
| **Second ring** | Shares a junction with a direct trail, not with the page trail | Lighter teal, thinner, **dashed** |
| **Nearby** | Passes through the view; no mapped junction with the page trail | Grey, thin, low opacity, no legend chip each |

- **Junction dots:** large white dots with a magenta ring where the page trail meets a direct trail; small dots where a direct trail meets a second-ring trail. A junction is never drawn for a nearby trail.
- **Roads, streets and city walkways** are left out of every layer unless the existing "Include forest roads, streets and city walkways" switch is on.

### The page trail versus the focus

The page keeps describing **the page trail** (the facts card never changes when something is tapped). **Selecting** a trail in the drawing or legend only moves the highlight and updates the focus card. Nothing is navigated, nothing disappears. **Open page** is the only thing that navigates (see 7).

## 4. Definitions

- **Page trail:** the trail the page describes.
- **Window:** the rectangle of ground drawn, in latitude and longitude.
- **Anchor:** the point the window is built around, when the trail has no useful size of its own.
- **Roles:** SELECTED, DIRECT, SECOND_RING, NEARBY, as above. A trail has one role per view.
- **Junction:** a point two trails share (the existing `trail_links` data). Only junctions drive roles; closeness never does.

## 5. Window and anchor rules

| Case | How measured | Window |
|---|---|---|
| Ordinary trail | 98% of trails (extent 10 miles or less and not a long trail) | The trail's main-cluster box plus **1 mile** on every side |
| Scattered trail (several separate places) | 512 trails | The cluster nearest the search point, plus 1 mile; the page note already says the name is used elsewhere |
| Long trail (25 mi or more) or very large trail (extent over 10 miles) | 46 trails in total (11 long, the rest large) | **Anchored**: a window of **1 mile around an anchor point** (see below) |

**Anchor point, in order:** (1) the junction the user arrived through (when a page is opened from another trail, the junction shared with it); (2) otherwise the junction nearest to the place searched or the phone's location; (3) otherwise **no anchor**: the page shows the whole-trail overview (the current sketch behaviour) with its junction dots and a short message "Open this trail from a connecting trail, or set a place, to see what is around it." The trail's own search point is **never** used as an anchor (for a 498-mile trail it is a meaningless centroid).

**Wider / Closer:** the margin steps through **1, 2 and 4 miles** (and back). It exists because density varies hugely (see 6). Default is 1 mile.

## 5b. Why these limits (measured on the v2.2 catalog)

Sampled over 1,417 ordinary hiking trails with a 1-mile margin:

| Layer | median | 90th percentile | 99th percentile | max |
|---|---|---|---|---|
| Direct | 1 | 4 | 8 | 19 |
| Second ring | 1 | 5 | 16 | 20 |
| Nearby, unconnected | 5 | 36 | 116 | 172 |
| Everything drawn | 8 | 41 | 124 | 173 |

- 263 of 1,417 views have no connections but something nearby; 59 are completely empty. 24 views exceed the second-ring cap of 12 and 113 exceed the nearby cap of 40.
- 85 of 1,417 views reach a long trail within two steps (directly or through the second ring).
- Three Corner Rock's Pacific Crest Trail is **not** a direct neighbour (it is two steps away through the North trail), which is why the second ring is needed.

## 6. Building the context (pure logic, in `:core`)

Given the page trail, the window and the "include roads" flag:

1. **Candidates:** every trail whose area (the stored main-cluster box) overlaps the window.
2. **Direct:** the page trail's linked trails that are candidates.
3. **Second ring:** for each direct trail, its linked trails that are candidates and are not the page trail or already direct. Each remembers the direct trail it came through ("via").
4. **Nearby:** all other candidates.
5. **Clip:** for each drawn trail, keep only the pieces (and the stretches of them) that fall inside the window. This matters: drawn naively, the Pacific Crest Trail would add 7,741 points to a view of Three Corner Rock; clipped it is a handful.
6. **Caps:** direct is not capped (it is the point of the view; the legend shows the first 5 with "Show all N"); second ring is capped at **12** (nearest the anchor first) with "+N more"; nearby is capped at **40** (nearest first) with "N more not drawn".
7. **Junctions:** between the page trail and direct trails; between direct and second-ring trails.

**Relationship text** for the focus card:

- Direct: "Connected to this trail at N junction(s), the nearest X mi from the centre of the view."
- Second ring: "Connected through Three Corner Rock Trail-North. No mapped junction with this trail."
- Nearby: "Nearby. No mapped junction with this trail." (It may cross or pass close without being joined in the map data.)
- Selected page trail: "This trail."

**Reach line** (one line under the facts, only when it applies): "Within two steps of the Pacific Crest Trail, through Three Corner Rock Trail-North." Shown when a long trail appears in the direct or second ring.

## 7. Interaction and navigation

- **Select:** tapping a legend chip, a Connects to row, or a line in the drawing (hit radius about 24 dp, nearest line wins) selects that trail. The drawing, legend and focus card update; the window does not move. Tapping empty space clears the selection.
- **Connects to rows select first.** A row tap now selects and highlights (the user sees where it is); **Open page** in the focus card (or a small chevron on the row) opens it. This is a deliberate change from opening immediately.
- **Open page:** pushes the selected trail's page onto the existing back stack, carrying the **junction** it shares with the previous page trail as its anchor. Because the previous trail is connected, **it appears in the new view as a direct trail**, so the original never disappears. Back pops as today.
- **Selection state** is kept across rotation and while returning from a page.
- **Show on map** is unchanged: it draws the **page trail's** lines on the Hike map and switches to the Hike tab. The focus card does not get a second map button.

Worked example (Three Corner Rock):

1. Open Three Corner Rock Trail: it is selected; the North trail is direct; the Pacific Crest Trail is second ring (dashed, "through Three Corner Rock Trail-North"); the reach line says it is within two steps of the PCT.
2. Tap the PCT chip: it highlights; the focus card says "Connected through Three Corner Rock Trail-North"; the view does not move.
3. Tap **Open page**: the PCT page opens anchored at the North/PCT junction; North is direct, Three Corner Rock is second ring. Back returns.

## 8. Architecture

```
 CatalogDatabase  ->  TrailContextSource (interface in :core)   <-- 3 questions, no new files:
                         trailsInBox(window, includeRoads)         trails whose stored box overlaps
                         links(uid)                                (exists)
                         geometry(uids)                            their lines (batch)
        |
 TrailContextBuilder (pure, in :core, unit-tested)  ->  TrailContext (roles, clipped lines, junctions, caps)
        |
 ContextRenderer: FlatCanvasRenderer (now)   /   MapRenderer (later, same TrailContext)
        |
 Trail Detail Page  (selection state, legend, focus card, Wider/Closer)
```

- **No new data files and no schema change.** The box query uses the geometry table's existing stored boxes; links already exist. One query over about 7,500 rows needs no index.
- **Known limit:** the stored box is for the main cluster only, so a scattered trail's other clusters are not found by the box query (7% of trails). Documented, acceptable for now; a full per-trail box is an easy later addition.
- **Why a model between data and drawing:** the later map version and the later Add To Hike (selecting trails in this view) both reuse `TrailContext` without touching data access.
- **Performance budget (suggested):** build the context in under 150 ms on the phone (maximum 173 lines drawn); one log line reports build and draw time.

## 9. Page changes

| Stays | Changes |
|---|---|
| Header, facts card, notes, Show on map, Save, Connects to list and its "Show all", Saved trails | The sketch card becomes the **Context card**; Connects to rows select first; a reach line; the old thumbnail sketch is removed |

## 10. Edge cases

| Case | Behaviour |
|---|---|
| Page trail has no lines | No drawing; existing note; Connects to list still works |
| No connections, nothing nearby (59 of 1,417) | Page trail alone, with "Nothing else is mapped nearby." |
| No connections, something nearby | Page trail plus dim nearby lines, legend says "no mapped junctions" |
| Dense area (nearby up to 172) | Caps apply; "Closer" narrows; "N more not drawn" |
| Direct neighbour is a long trail | Drawn clipped to the window; legend shows it with a "long trail" tag |
| Long trail, no anchor | Whole-trail overview and the message in 5; no rings |
| Scattered neighbour whose junction is outside the window | Not drawn; still in the Connects to list |
| Same name, different spelling | Normal direct trail, with the existing label |
| Road-like trails | Hidden unless the switch is on |

## 11. Deferred

Loop hints; Add To Hike (it will become selection in this view); distance totals; a map-based renderer; pinch zoom and pan; labels on lines; trailheads; elevation; catalog v3; saving a map of the area.

## 12. Test plan

**Unit tests (`:core`)**
- Roles on synthetic networks: direct, second ring (with its "via"), nearby, and that a trail is never two roles.
- Window rules: ordinary, scattered, long, and the anchor order.
- Caps and the "N more" counts; clipping of a long line to the window.
- Relationship text and the reach line.

**Real-data acceptance (against the shipped files)**
| View | Direct | Second ring | Nearby |
|---|---|---|---|
| Three Corner Rock Trail | North | Pacific Crest Trail | 0 |
| Three Corner Rock Trail-North | PCT, Three Corner Rock | none | 1 |
| PCT anchored at the North junction | North | Three Corner Rock | 1 |
| PCT anchored there, 2 miles | North | Three Corner Rock | 1 |
| PCT anchored there, 4 miles | Cedar Mountain, Heartbreak Ridge, Sedum Ridge, Snag Creek, North, West Table Mountain | Table Mountain, Three Corner Rock | 3 |
| Round Lake Loop | Lacamas Park Trails, Lake to Lake Trail, Lilly Fields Trail | 9 | 10 |
| Dog Mountain Trail | Augspurger Trail, Dog-Augspurger Tie Trail, Old Loggers' Trail | none | 0 |

**On the phone:** Round Lake Loop (3 direct, 9 second ring, 10 nearby), Three Corner Rock, its North trail, PCT via the junction, Dog Mountain, Mailbox Peak (12 nearby), a dense urban trail, Klickitat Trail (long and disconnected), Elk Creek Trail (scattered); airplane mode; rotation; time to draw from the log line.

## 13. Risks

- **Clutter** in dense places (mitigated by caps and Wider/Closer).
- **Thin lines are hard to tap**; the legend is the reliable path.
- **"Nearby" read as "connected"**: wording and style must be clear; the focus card says "no mapped junction".
- **Hubs:** a direct long trail clipped to the window is fine, but the second ring through it can still add many trails.
- **Flat drawing has no terrain**; users may expect pinch zoom.
- **Scattered trails** are imperfect (box query only sees the main cluster).
- **Selecting first on Connects to rows** adds a tap for people used to opening immediately.

## 14. Decisions to confirm before building

1. Default margin 1 mile, Wider/Closer steps 1, 2 and 4 miles.
2. Caps: second ring 12, nearby 40.
3. Connects to rows select first; Open page is explicit.
4. The reach line is included.
5. The wording for a long trail with no anchor.
6. The nearby layer follows the "Include forest roads" switch.

## 15. Delivery shape

One delivery, because there is no data change: the context logic and tests in `:core`, the box and batch queries, the flat renderer, and the page integration. Show on map, search and saved trails are untouched.
