package com.trailhead.app.catalog

import android.util.Log
import com.trailhead.app.catalog.db.CatalogDatabase
import com.trailhead.app.catalog.db.TrailDao
import com.trailhead.app.catalog.db.TrailEntity
import com.trailhead.core.catalog.CatalogCoverage
import com.trailhead.core.catalog.FtsQuery
import com.trailhead.core.catalog.FuzzyVocabulary
import com.trailhead.core.catalog.GeoSearch
import com.trailhead.core.catalog.MatchMode
import com.trailhead.core.catalog.NameRanker
import com.trailhead.core.catalog.NameSearchResult
import com.trailhead.core.catalog.PolylineCodec
import com.trailhead.core.catalog.RegionInfo
import com.trailhead.core.catalog.SearchText
import com.trailhead.core.catalog.TrailCatalog
import com.trailhead.core.catalog.TrailGeometry
import com.trailhead.core.catalog.TrailLink
import com.trailhead.core.catalog.TrailHit
import com.trailhead.core.catalog.TrailRecord
import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.MapArea
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The trail catalog backed by the local database. Nothing here touches the network.
 *
 * Nearby: an indexed rectangle lookup, then an exact distance check. Name: the FTS5 index, widened step by step
 * only when it finds nothing (spelling correction, then "most of the words").
 */
class RoomTrailCatalog(private val dao: TrailDao) : TrailCatalog {
    private val vocabularyLock = Mutex()
    private var vocabulary: FuzzyVocabulary? = null

    override suspend fun nearby(lat: Double, lon: Double, radiusMiles: Double, includeRoads: Boolean, limit: Int): List<TrailHit> {
        val box = GeoSearch.boundingBox(lat, lon, radiusMiles)
        return dao.inBox(box.south, box.west, box.north, box.east, hikingFlag(includeRoads))
            .asSequence()
            .map { TrailHit(it.toRecord(), GeoSearch.milesBetween(lat, lon, it.lat, it.lon)) }
            .filter { (it.distanceMiles ?: Double.MAX_VALUE) <= radiusMiles }
            .sortedBy { it.distanceMiles }
            .take(limit)
            .toList()
    }

    override suspend fun searchByName(query: String, near: GeoPoint?, includeRoads: Boolean, limit: Int): NameSearchResult {
        val tokens = SearchText.tokens(query)
        if (tokens.isEmpty()) return NameSearchResult(emptyList(), MatchMode.EXACT)
        val core = SearchText.significant(tokens)
        val hiking = hikingFlag(includeRoads)

        val found = LinkedHashMap<String, TrailEntity>()
        suspend fun run(match: String?) {
            if (match == null) return
            dao.fullTextSearch(match, hiking, CANDIDATES).forEach { found.putIfAbsent(it.uid, it) }
        }

        var mode = MatchMode.EXACT
        if (CatalogDatabase.fullTextAvailable) {
            try {
                run(FtsQuery.allPrefix(core))
                var corrections = emptyList<String>()
                if (found.isEmpty()) {
                    val vocab = vocabulary()
                    val groups = core.map { listOf(it) + vocab.suggest(it) }
                    corrections = groups.flatMap { it.drop(1) }
                    if (corrections.isNotEmpty()) {
                        run(FtsQuery.expanded(groups))
                        mode = MatchMode.FUZZY
                    }
                }
                if (found.isEmpty() && core.size > 1) {
                    run(FtsQuery.anyPrefix(core + corrections))
                    mode = MatchMode.PARTIAL
                }
            } catch (e: Exception) {
                // A device whose SQLite rejects the index must still be able to search.
                Log.e(TAG, "Full-text search failed; scanning instead", e)
                found.clear()
                scan(core, hiking).forEach { found[it.uid] = it }
                mode = MatchMode.EXACT
            }
        } else {
            scan(core, hiking).forEach { found[it.uid] = it }
        }

        val normalized = SearchText.normalize(query)
        val ranked = found.values.mapNotNull { entity ->
            val record = entity.toRecord()
            // After widening to "any word", keep only trails that match at least half of what was typed.
            if (mode == MatchMode.PARTIAL && NameRanker.coverage(record, tokens) < 0.5) return@mapNotNull null
            val miles = near?.let { GeoSearch.milesBetween(it.lat, it.lon, record.lat, record.lon) }
            TrailHit(record, miles, NameRanker.score(record, tokens, normalized, miles))
        }.sortedWith(compareByDescending<TrailHit> { it.score }.thenBy { it.distanceMiles ?: Double.MAX_VALUE })
            .take(limit)
        return NameSearchResult(ranked, mode)
    }

    override suspend fun coverage(): CatalogCoverage = CatalogCoverage(
        dao.regions().map {
            RegionInfo(it.region, it.version, it.trailCount, MapArea(it.minLat, it.minLon, it.maxLat, it.maxLon))
        }
    )

    override suspend fun hasGeometry(uid: String): Boolean = dao.geometryCount(uid) > 0

    override suspend fun previewGeometry(uid: String): TrailGeometry? {
        val row = dao.geometry(uid) ?: return null
        val parts = PolylineCodec.decodeParts(row.polyline)
        if (parts.isEmpty()) return null
        val fit = if (row.fitSouth != null && row.fitWest != null && row.fitNorth != null && row.fitEast != null) {
            MapArea(row.fitSouth, row.fitWest, row.fitNorth, row.fitEast)
        } else {
            null
        }
        return TrailGeometry(parts, fit, row.clusters, row.spreadMiles)
    }

    override suspend fun trailsInBox(window: MapArea, includeRoads: Boolean): List<TrailRecord> =
        dao.trailsInBox(window.south, window.west, window.north, window.east, hikingFlag(includeRoads)).map { it.toRecord() }

    override suspend fun geometries(uids: Collection<String>): Map<String, List<List<GeoPoint>>> {
        if (uids.isEmpty()) return emptyMap()
        return uids.distinct().chunked(500).flatMap { dao.geometriesFor(it) }
            .associate { it.uid to PolylineCodec.decodeParts(it.polyline) }
    }

    override suspend fun trail(uid: String): TrailRecord? = dao.trailByUid(uid)?.toRecord()

    override suspend fun trailsNamed(name: String): List<TrailRecord> = dao.trailsNamed(name).map { it.toRecord() }

    override suspend fun links(uid: String): List<TrailLink> {
        val rows = dao.linksOf(uid)
        if (rows.isEmpty()) return emptyList()
        val others = dao.trailsByUid(rows.map { it.otherUid }.distinct()).associateBy { it.uid }
        // A link to a trail that is not in the catalog (for example one dropped as junk) is simply not shown.
        return rows.mapNotNull { row -> others[row.otherUid]?.let { TrailLink(it.toRecord(), row.lat, row.lon, row.shared) } }
    }

    override suspend fun geometry(uid: String): List<GeoPoint>? =
        previewGeometry(uid)?.parts?.flatten()?.takeIf { it.size >= 2 }

    /** Slow fallback with no full-text index: every trail whose search text has a word starting with each typed word. */
    private suspend fun scan(core: List<String>, hiking: Int): List<TrailEntity> =
        dao.all(hiking).filter { entity ->
            val words = entity.searchName.split(' ')
            core.all { q -> words.any { it.startsWith(q) } }
        }

    private suspend fun vocabulary(): FuzzyVocabulary = vocabularyLock.withLock {
        vocabulary ?: FuzzyVocabulary(dao.searchNames()).also { vocabulary = it }
    }

    private fun hikingFlag(includeRoads: Boolean) = if (includeRoads) 0 else 1

    private companion object {
        const val TAG = "TrailCatalog"
        const val CANDIDATES = 300
    }
}

/** A database row as the plain record the shared logic works with. */
internal fun TrailEntity.toRecord() = TrailRecord(
    uid = uid, region = region, trailId = trailId, name = name, searchName = searchName, lengthMiles = lengthMiles,
    lat = lat, lon = lon, fclass = fclass, hiking = hiking, ref = ref, osmId = osmId,
)
