# Trailhead: Recovery

How to get back to work after a sandbox reset, a new conversation, a repository clone or transfer, or a long break.

## 1. What is the source of truth

In this order:
1. **The owner's Git repository.** It holds the owner's own fixes, which Claude may never have seen.
2. **Delivered zips** (in the owner's Downloads, and in Claude's outputs folder for that conversation). They are overlays, not snapshots.
3. **Claude's sandbox.** Disposable. Assume it can vanish at any time.
4. **Chat memory.** Least reliable. These documents exist so it is not needed.

**A new conversation starts with an empty sandbox.** It has no outputs and no uploads. The owner must provide the files.

**State (2026-12-30).** Stage 1 (recording durability) is pushed through `844fa24`; device acceptance is partly done (PROJECT_STATE.md section 2). Git is the only complete copy: the zips delivered for this work are not replayed by section 4B.

## 2. What must be preserved

| Item | Where | If lost |
|---|---|---|
| Source code and these documents | Git repository | Rebuild from all zips (section 4B) |
| `wa_trails_catalog_v2_2.csv` | **Owner only, not in the repo** | Cannot regenerate data; the shipped assets still work |
| `wa_trails_catalog_v2_2_geometry.gpkg` | **Owner only, not in the repo** | Same |
| `watrailsraw_v2.gpkg` (raw segments) | Owner only | Not used by the 2A network; keep as history |
| Pipeline code, `stevens_pass.json`, workflows | Git, `tools/osm_pipeline/`, `.github/workflows/` (verify) | Restore from milestone zips |
| `washington-261222.osm.pbf` | Local: `C:\Users\xbr3w\Desktop\app\washington-261222.osm.pbf`. Independent backup confirmed by owner; backup location and copied-file hash not recorded here. SHA-256: `04238fae2ba9beead035d8aa8d83da3a37d795abcc66208886cfaf92ecaebb71`. Not stored in Git. | Restore from the verified backup or reacquire the exact source snapshot if available. |
| `wa-trail-network.sqlite` | Local: `C:\Users\xbr3w\Desktop\app\trailhead\wa-trail-network.sqlite` (inside the project folder; never commit it). SHA-256: `073f0222cbda14c8724f8fa7316b1138251e322a7fde0a3ed3d5b024387f29ef`. Not stored in Git; independent backup on another hard drive confirmed by owner. Backup location and copied-file checksum not recorded or independently verified. | Restore from backup if available, otherwise rebuild from the matching PBF and pipeline version. |
| Runtime routing database and manifest | Owner's output folder and phone | Rebuild (DATASETS.md section 12) |
| Milestone reports | Milestone 1 and 2B committed in `docs/reports/`; Milestone 2C technical report already committed in `docs/reports/milestone-2c-stevens-pass.md`. Original Milestone 2A execution report not recovered. | Preserve recovered reports in Git; reruns create new evidence rather than replacing original execution records. |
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

> Read PROJECT_STATE.md, then ARCHITECTURE.md (including section 6.2), DECISIONS.md, DATASETS.md, ROADMAP.md, RECOVERY.md and NETWORK_MILESTONES.md. Verify the repository against RECOVERY.md section 5 before changing anything, and tell me what you cannot verify.

Claude should then check files, not trust the documents blindly, and **not** start feature work until the owner asks.

## 4. Reconstruction

### 4A. From the repository (normal case)
```
git clone <repo>            # or unzip the archive
cd trailhead
.\gradlew :core:testDebugUnitTest :wear:testDebugUnitTest :app:assembleDebug :wear:assembleDebug
```
If PowerShell reports that `JAVA_HOME` is not set, set it to Android Studio's Java:
```
$jdk = "C:\Program Files\Android\Android Studio\jbr"
[Environment]::SetEnvironmentVariable("JAVA_HOME", $jdk, "User")
$env:JAVA_HOME = $jdk
```
If a build says `classes.jar` is in use, close Android Studio or restart, then delete `core\build`.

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

This script covers the Android app only, up to `step1-fixes`. It does not replay the OSM pipeline zips (`trailhead-milestone-2a.zip` is named in NETWORK.md; the 2B and 2C zip names are not recorded). Use Git for `tools/osm_pipeline/`.

### 4C. Regenerate the data
Command in DATASETS.md section 3. On 2026-12-22 it reproduced all three shipped files byte for byte in about 11 s.

## 5. Verifying a rebuild

**Files** (as of 2026-12-30, at `844fa24`)
- Kotlin: 158 main files (core 57, app 69, wear 32) and 58 test files with 391 `@Test`.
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

**Recording checks (watch).** Log tag `TrailheadGps` shows batch sizes and ages, with no coordinates. The watch log is small and resets its size on restart: run `adb logcat -G 16M`, then save straight after a hike with `adb logcat -d -s TrailheadGps`. Watch files: `adb shell run-as com.trailhead.hike ls -lR files` (`recording/`, `outbox/`, `outbox-sent/`). Journals and GPX files contain locations; never commit them.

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
- If `git add .` fails with "Permission denied" under `caches/`, Gradle's user home is inside the project: run `.\gradlew --stop`, ignore `/caches/ /daemon/ /wrapper/ /native/ /android/ /notifications/ /jdks/ /.tmp/ /kotlin-profile/` (keep the leading slash so `gradle/wrapper/` stays tracked), and move the Gradle home back to its default.
- Kotlin block comments nest: never write `/*` inside one.
- `docs/TRAIL_CATALOG.md` is historical; do not treat it as current.

## 9. The OSM network pipeline

The repository is `bassfoo49/trailhead`. It is public, and the owner has chosen to keep it so for now; never commit personal data, databases or keys. Commands run from its root unless noted. They are copied from the pipeline documents and were **not rerun** for this update.

**Expiring artifacts.** `wa-trail-network` (database) is kept 14 days from the 2A run; retention of the report artifacts is not recorded. The snapshot is dated 2026-12-22, so expiry is no earlier than about 2027-01-05. The exact run date is not recorded. Download now:

```
gh run list
gh run download RUN_ID -n wa-trail-network -D network
gh run download RUN_ID -n wa-osm-validation -D network-reports
```

**Verify checksums** (PowerShell; compare with DATASETS.md sections 10 and 11):

```
Get-FileHash network\wa-trail-network.sqlite -Algorithm SHA256
Get-FileHash washington-261222.osm.pbf -Algorithm SHA256
```

**Rebuild the network.** GitHub > Actions > "Washington OSM download and validation" > Run workflow (default `snapshot_url` checks the PBF hash). Locally: `pip install -r tools/osm_pipeline/requirements-dev.txt`, `python -m pytest tools/osm_pipeline/tests`, then `validate_pbf.py` and `build_network.py` with the arguments in the workflow file (not copied here), then `validate_network.py FILE.sqlite`.

The R-tree indexed runtime database (DATASETS.md section 12) has a different hash by design; keep the verified 2A database unchanged.

A rebuild can have the same content but a different file hash if SQLite or library versions differ. The 2B and 2C commands refer to the old hash, so record a new one and check content before replacing it.

**Geographic validation** (Python 3.10+, no packages): Actions > "Washington geographic validation" with the 2A run ID, or:

```
python tools/osm_pipeline/geographic/validate_geography.py network/wa-trail-network.sqlite --expected-sha256 073f0222cbda14c8724f8fa7316b1138251e322a7fde0a3ed3d5b024387f29ef
```

Exit 0: report written. 1: hash mismatch or database changed. 2: schema mismatch.

**Stevens Pass connector** (from the experiment folder, which holds its README; packages from `../requirements-dev.txt`; folder name not recorded):

```
python build_connector.py --pbf <washington-261222.osm.pbf> --db <wa-trail-network.sqlite>
python overlay.py --db <wa-trail-network.sqlite>
$env:TRAILHEAD_DB="<wa-trail-network.sqlite>"
$env:TRAILHEAD_CONNECTOR="out\connector.sqlite"
python -m pytest test_connector.py -v
```

Expect 6 passing tests [reported]. Hash the database before and after: it must not change.

**Keep out of Git:** `data/`, `out/`, `report/`, `geo-report/`, `network/`, `network-reports/`, `*.pbf`, `*.sqlite`. Check that `.gitignore` covers them. Small finished reports are worth copying to `docs/reports/`.

Note: section 2 suggests `data/source/` for the catalog exports, but `data/` is not to be committed for the pipeline. Unresolved: confirm the ignore rule, or keep those exports elsewhere.
