# Changes not yet in the recovery kit

Fold these into the recovery kit at its next update, then delete this file. Base commit: `c60e470`.

## Fix slice (2026-12-26). Build and phone result: not yet reported
1. Old routing database is kept while a hike may be running: `HikeMarker` on the phone, 24 h memory. A hike the phone never heard from is still not detected. (Decision 8)
2. Unsaved plan persists in `plan-draft.json` (`PlanDraft`, `PlanSession`).
3. Undo reverses any change, including trims and Clear; 50 states.
4. My routes flags gaps and prohibited paths.
5. Planner is embedded in the Trails list with a full-screen option (Decision 5). Opening from a trail page goes straight to full screen, and the trail page keeps its own browse map.
6. Unused sketch canvas removed from `TrailSketch.kt`.
7. `wrapper/`, `native/`, `android/` to be untracked and ignored (separate commit; files stay on disk and in history).

## Not done
- App module still has no tests; new logic was put in `:core` with tests.
- No safety features, elevation, off-route alert or ETA.

## Owner feedback
- 2026-12-26: a quick run-through shows planning by segment is viable and works; a list of improvements will follow from testing.
