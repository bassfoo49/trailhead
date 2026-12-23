package com.trailhead.app.catalog

import android.content.Context
import android.util.Log
import com.trailhead.app.catalog.db.CatalogDatabase
import com.trailhead.app.catalog.db.GeometryEntity
import com.trailhead.app.catalog.db.RegionEntity
import com.trailhead.app.catalog.db.TrailDao
import com.trailhead.app.catalog.db.TrailEntity
import com.trailhead.app.catalog.db.TrailLinkEntity
import com.trailhead.core.catalog.CatalogCsv
import com.trailhead.core.catalog.CatalogVersion
import com.trailhead.core.catalog.GeometryCsv
import com.trailhead.core.catalog.ConnectorRule
import com.trailhead.core.catalog.LinkRow
import com.trailhead.core.catalog.LinksCsv
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Loads the catalog files in assets/catalog into the database, once per file version.
 *
 * Adding a state is adding a file, with no code change:
 *   catalog/or-hiking-catalog-v1.csv      the trails of Oregon (same columns as Washington's)
 * Versions may have a point release: v2, v2.1 and v3 are ordered by their numbers, and only the newest counts.
 *   catalog/or-hiking-geometry-v1.csv     optional: their lines (columns: trail_id, polylines, points, fit_*), same version
 * A new version of a file (v2) replaces that state's rows the next time the app starts.
 */
object CatalogImporter {
    private const val TAG = "TrailCatalog"
    private const val CATALOG_DIR = "catalog"
    private const val BATCH = 500

    private val TRAIL_FILE = Regex("""^([a-z]{2,8})-hiking-catalog-(v\d+(?:\.\d+)*)\.csv$""")
    private val LINKS_FILE = Regex("""^([a-z]{2,8})-hiking-links-(v\d+(?:\.\d+)*)\.csv$""")
    private val GEOMETRY_FILE = Regex("""^([a-z]{2,8})-hiking-geometry-(v\d+(?:\.\d+)*)\.csv$""")

    data class Source(val region: String, val version: String, val path: String)

    fun trailFiles(context: Context): List<Source> = discover(context, TRAIL_FILE)

    fun geometryFiles(context: Context): List<Source> = discover(context, GEOMETRY_FILE)

    fun linkFiles(context: Context): List<Source> = discover(context, LINKS_FILE)

    private fun discover(context: Context, pattern: Regex): List<Source> =
        context.assets.list(CATALOG_DIR).orEmpty().mapNotNull { file ->
            pattern.matchEntire(file)?.let { Source(it.groupValues[1], it.groupValues[2], "$CATALOG_DIR/$file") }
        }
            // Only the newest version of each state's file counts, so an old file left in assets is simply ignored.
            .groupBy { it.region }
            .map { (_, versions) -> versions.maxWith(Comparator { a, b -> CatalogVersion.compare(a.version, b.version) }) }
            .sortedBy { it.region }

    /**
     * Imports every trail file that is new or has a newer version, then rebuilds the search index once.
     * Returns the number of trails in the catalog. [onProgress] gets 0..1 and a short message.
     */
    suspend fun importTrails(context: Context, dao: TrailDao, onProgress: (Float, String) -> Unit): Int {
        val sources = trailFiles(context)
        check(sources.isNotEmpty()) { "No catalog file found in assets/$CATALOG_DIR (expected e.g. wa-hiking-catalog-v1.csv)" }

        val loaded = dao.regions().associateBy { it.region }
        val pending = sources.filter { loaded[it.region]?.version != it.version }

        pending.forEachIndexed { index, source ->
            currentCoroutineContext().ensureActive()
            val label = com.trailhead.core.catalog.RegionNames.label(source.region)
            val base = index.toFloat() / pending.size
            val span = 1f / pending.size
            onProgress(base, "Reading the $label trail list\u2026")

            val result = context.assets.open(source.path).bufferedReader(Charsets.UTF_8).use { CatalogCsv.parse(source.region, it) }
            val bounds = checkNotNull(result.bounds) { "${source.path} has no usable trails" }
            Log.i(TAG, "${source.path}: ${result.records.size} trails, ${result.skipped} skipped")
            onProgress(base + span * 0.4f, "Saving $label trails\u2026")

            val entities = result.records.map {
                TrailEntity(
                    uid = it.uid, region = it.region, trailId = it.trailId, name = it.name, searchName = it.searchName,
                    lengthMiles = it.lengthMiles, lat = it.lat, lon = it.lon, fclass = it.fclass, hiking = it.hiking,
                    ref = it.ref, osmId = it.osmId,
                )
            }
            dao.replaceRegion(
                source.region,
                entities,
                RegionEntity(
                    region = source.region, version = source.version, trailCount = entities.size,
                    minLat = bounds.south, minLon = bounds.west, maxLat = bounds.north, maxLon = bounds.east,
                    importedAt = System.currentTimeMillis(),
                    // A new trail file invalidates that state's lines: they are matched by trail id.
                    geometryVersion = null,
                ),
            )
        }

        // The index only changes with the trails, so it is rebuilt after an import (or if it was just created empty).
        if (CatalogDatabase.fullTextAvailable && (pending.isNotEmpty() || CatalogDatabase.searchIndexIsNew)) {
            onProgress(0.9f, "Building the search index\u2026")
            dao.rebuildSearchIndex()
        }
        onProgress(1f, "Ready")
        return dao.count()
    }

    /**
     * Imports the line files (`<state>-hiking-geometry-<version>.csv`) for states whose trails are loaded. Optional, and
     * done after the catalog is already searchable. The lines are used exactly as prepared (see
     * tools/prepare_trail_geometry.py): nothing is joined, ordered or simplified on the phone.
     *
     * A geometry file is only used with the catalog of the same version. Trail ids are renumbered by every export, so
     * lines from another export would be drawn on the wrong trails.
     */
    suspend fun importGeometry(context: Context, dao: TrailDao) {
        val loaded = dao.regions().associateBy { it.region }
        for (source in geometryFiles(context)) {
            currentCoroutineContext().ensureActive()
            val region = loaded[source.region] ?: continue
            if (region.version != source.version) {
                Log.w(TAG, "${source.path} belongs to catalog ${source.version}, but ${source.region} is on ${region.version}; not imported")
                continue
            }
            if (region.geometryVersion == source.version) continue

            val rows = ArrayList<GeometryEntity>()
            context.assets.open(source.path).bufferedReader(Charsets.UTF_8).use { reader ->
                for (row in GeometryCsv.rows(reader)) {
                    rows += GeometryEntity(
                        uid = "${source.region}:${row.trailId}",
                        polyline = row.polylines,
                        points = row.points,
                        fitSouth = row.fit?.south,
                        fitWest = row.fit?.west,
                        fitNorth = row.fit?.north,
                        fitEast = row.fit?.east,
                        clusters = row.clusters,
                        spreadMiles = row.spreadMiles,
                    )
                }
            }
            Log.i(TAG, "${source.path}: lines for ${rows.size} trails")
            dao.replaceGeometry(source.region, rows, region.copy(geometryVersion = source.version))
        }
    }

    /**
     * Imports the links file (`<state>-hiking-links-<version>.csv`): where trails meet. Same rules as the lines: used
     * only with the catalog of the same version, and imported once. Each meeting is stored from both trails' sides.
     */
    suspend fun importLinks(context: Context, dao: TrailDao) {
        // Read the regions fresh: the lines import just before this one updated them.
        val loaded = dao.regions().associateBy { it.region }
        for (source in linkFiles(context)) {
            currentCoroutineContext().ensureActive()
            val region = loaded[source.region] ?: continue
            if (region.version != source.version) {
                Log.w(TAG, "${source.path} belongs to catalog ${source.version}, but ${source.region} is on ${region.version}; not imported")
                continue
            }
            if (region.linksVersion == source.version) continue

            val rows = ArrayList<TrailLinkEntity>()
            val meetings = ArrayList<LinkRow>()
            context.assets.open(source.path).bufferedReader(Charsets.UTF_8).use { reader ->
                for (row in LinksCsv.rows(reader)) {
                    meetings += row
                    val a = "${source.region}:${row.trailA}"
                    val b = "${source.region}:${row.trailB}"
                    rows += TrailLinkEntity(uid = a, otherUid = b, kind = row.kind, lat = row.lat, lon = row.lon, shared = row.shared)
                    rows += TrailLinkEntity(uid = b, otherUid = a, kind = row.kind, lat = row.lat, lon = row.lon, shared = row.shared)
                }
            }
            Log.i(TAG, "${source.path}: ${rows.size / 2} places where trails meet")
            // Bridges, stairs and the like that join a hiking trail are part of it (see ConnectorRule). Done before the
            // version is recorded, so an interrupted import does it again.
            val records = dao.trailsOfRegion(source.region).map { it.toRecord() }
            val connectors = ConnectorRule.promoted(records, meetings)
            connectors.toList().chunked(500).forEach { dao.markHiking(it) }
            Log.i(TAG, "${connectors.size} connectors shown with the hiking trails")
            dao.replaceLinks(source.region, rows, region.copy(linksVersion = source.version))
        }
    }
}
