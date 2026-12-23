# Trailhead: Recovery

How to get back to work after a sandbox reset, a new conversation, a repository clone or transfer, or a long break.

## 1. What is the source of truth

In this order:
1. **The owner's Git repository.** It holds the owner's own fixes, which Claude may never have seen.
2. **Delivered zips** (in the owner's Downloads, and in Claude's outputs folder for that conversation). They are overlays, not snapshots.
3. **Claude's sandbox.** Disposable. Assume it can vanish at any time.
4. **Chat memory.** Least reliable. These documents exist so it is not needed.

**A new conversation starts with an empty sandbox.** It has no outputs and no uploads. The owner must provide the files.

## 2. What must be preserved

| Item | Where | If lost |
|---|---|---|
| Source code and these documents | Git repository | Rebuild from all zips (section 4B) |
| `wa_trails_catalog_v2_2.csv` | **Owner only, not in the repo** | Cannot regenerate data; the shipped assets still work |
| `wa_trails_catalog_v2_2_geometry.gpkg` | **Owner only, not in the repo** | Same |
| `watrailsraw_v2.gpkg` (raw segments) | Owner only | Needed for any routing work |
| Benchmark workbook, QGIS project and export steps | Owner only | Catalog cannot be reproduced the same way |
| Shipped assets (3 CSVs) | Repo, `app/src/main/assets/catalog/` | Regenerate from the two exports |
| Signing key / keystore | Owner's machine | Watch and phone must be signed alike to sync |
| Recorded hikes, photos, saved trails | **Phone only** | Gone; there is no backup |

**Recommended now:** commit the two source exports (for example under `data/source/`), or back them up somewhere durable. Checksums are in DATASETS.md.

## 3. Starting a new Claude session

Ask the owner for:
- the repository, for example `git archive --format=zip -o trailhead-repo.zip HEAD` (committed files only), or a GitHub link;
- what happened on the last build and phone test;
- the two source exports, only if data must be regenerated.

A starter message the owner can paste:

> Read PROJECT_STATE.md, then ARCHITECTURE.md, DECISIONS.md, DATASETS.md, ROADMAP.md and RECOVERY.md. Verify the repository against RECOVERY.md section 5 before changing anything, and tell me what you cannot verify.

Claude should then check files, not trust the documents blindly, and **not** start feature work until the owner asks.

## 4. Reconstruction

### 4A. From the repository (normal case)
```
git clone <repo>            # or unzip the archive
cd trailhead
.\gradlew :core:testDebugUnitTest :app:assembleDebug
```
On the owner's Windows machine `local.properties` (SDK path) is not committed; Android Studio recreates it.

### 4B. From the delivered zips (sandbox reset, repository lost)
Run with `O` = folder holding the zips and `DEST` = an empty folder. Order matters: later zips overwrite earlier ones.

<!-- rebuild:start -->
```bash
set -e
mkdir -p "$DEST" && cd "$DEST"
T=$(mktemp -d); unzip -oq "$O/trailhead.zip" -d "$T"
if [ -d "$T/trailhead" ]; then cp -r "$T/trailhead/." .; else cp -r "$T/." .; fi
cp "$O/libs.versions.toml" gradle/libs.versions.toml
for z in build-files-update slice-a-wear vitals-no-ring sunset-clock-fix slice-b-wear exercise-service-fix \
  slice-b-fixes hike-time-label slice-c-wear storm-overlay-fix sync-slice listener-comment-fix app-slice-1 \
  app-slice-2 map-slice offline-maps-fix offline-download-fix map-fixes routes-slice trails-slice trails-fixes \
  follow-and-basemap trail-catalog catalog-v2 catalog-v21 trail-preview trail-links trail-detail-page \
  trail-context recovery-kit step1-fixes; do
  if [ -f "$O/$z.zip" ]; then unzip -oq "$O/$z.zip" -d .; else echo "MISSING $z.zip"; fi
done
# A zip cannot delete files, so remove what later steps deleted.
A=app/src/main/kotlin/com/trailhead/app
rm -f $A/ui/map/MapTab.kt $A/ui/map/LiveWatchPanel.kt $A/ui/routes/RoutesTab.kt $A/ui/gear/GearTab.kt $A/trails/OverpassClient.kt
rmdir $A/ui/routes $A/ui/gear 2>/dev/null || true
C=core/src
for f in OverpassParser OverpassQueries OsmTrail SearchTerms; do rm -f $C/main/kotlin/com/trailhead/core/osm/$f.kt; done
for f in OverpassParserTest OverpassQueriesTest SearchTermsTest; do rm -f $C/test/kotlin/com/trailhead/core/osm/$f.kt; done
for v in v1 v2 v2.1; do rm -f app/src/main/assets/catalog/wa-hiking-catalog-$v.csv; done
```
<!-- rebuild:end -->

This gives Claude's version of the code, **without** any local fixes the owner made. Compare with whatever the owner still has.

### 4C. Regenerate the data
Command in DATASETS.md section 3. On 2026-12-22 it reproduced all three shipped files byte for byte in about 11 s.

## 5. Verifying a rebuild

**Files** (as of 2026-12-22, excluding later work)
- Kotlin: 130 main files (core 41, app 60, wear 29) and 39 test files with 286 `@Test`.
- Assets: exactly three CSVs, all `v2.2`, matching the sizes and SHA-256 values in DATASETS.md (CRLF conversion changes both).
- No file name containing `Overpass`.

**Data facts**
- Catalog 7,543 rows; 7,541 imported; about 94% flagged as hiking.
- Links 7,317 rows; Pacific Crest Trail has 182 neighbours; Klickitat Trail none.
- Three Corner Rock Trail meets only its North trail; the North trail meets the PCT; Three Corner Rock does not meet the PCT.

**Tests:** `.\gradlew :core:testDebugUnitTest`. The real-data tests assert the facts above and the context views. They skip silently if they cannot find the assets, so check they **ran**, not only that the build was green.

## 6. Checking on the phone

Log tags: `adb logcat -s TrailCatalog TrailContext`. `adb` is under `%LOCALAPPDATA%\Android\Sdk\platform-tools`.

1. First launch imports the catalog; lines and links follow a few seconds later.
2. Search "Dog Mountain Trail", "near me", and a typed place.
3. Trail Preview: "Show on map" draws the lines.
4. Detail page: save a trail, force-close, reopen; it is still saved.
5. Context: Three Corner Rock shows the North trail connected and the PCT dashed; tapping the PCT only highlights it; "Open page" keeps the previous trail in view.
6. Airplane mode: search and pages still work; downloaded maps draw.

## 7. A real example: the sandbox resets

The sandbox has been wiped twice during this project. The second time was in the middle of building Trail In Context.

- **Symptom:** a command failed with `cd: /tmp/ctx: No such file or directory`, and the project folder was gone too.
- **Survived:** the delivered zips in the outputs folder, and the uploaded source exports.
- **Lost:** the working project tree and every analysis tool in `/tmp` and `/home/claude`, including a Python port of the classifier and a reference implementation of the context builder.
- **Recovery:** the zips were replayed in order and the deleted files removed again (4B). The classifier port was rewritten from the Kotlin and confirmed by reproducing its count (7,105 hiking trails). The reference builder was rewritten and used to set the expected test values.
- **What it taught:**
  - Deliver work as soon as it is coherent; what was only in the sandbox is gone.
  - Put expected values into tests in the repository, not in scratch scripts.
  - Recheck numbers after rebuilding. Redoing them exposed figures in the Trail In Context spec that had come from a rougher method.
  - Reference tools still live only in the sandbox. The expected values survive in `TrailContextRealDataTest`; the tools themselves would need rewriting.

## 8. Known traps

- Zips cannot delete files; stale files can linger in the owner's repo (`cleanup-overpass.ps1`, `remove-old-catalogs.ps1`; an unused `wear/logic/BreadcrumbProjector.kt` remains).
- Gradle 9.6.0 breaks the build; keep 9.5.0.
- If `git add .` fails with "Permission denied" under `caches/`, Gradle's user home is inside the project: run `.\gradlew --stop`, ignore `caches/ daemon/ wrapper/ native/ notifications/ jdks/ .tmp/ kotlin-profile/`, and move the Gradle home back to its default.
- Kotlin block comments nest: never write `/*` inside one.
- `docs/TRAIL_CATALOG.md` is historical; do not treat it as current.
