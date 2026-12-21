package com.trailhead.core.catalog

import com.trailhead.core.geo.MapArea
import java.io.Reader

/**
 * Reads a trail catalog exported from QGIS (see docs/TRAIL_CATALOG.md for the columns).
 *
 * Needed columns: name, search_lat, search_lon. Used when present: trail_id, distance_miles (the trail's length
 * in miles), fclass, ref, osm_id, search_name. Everything else (fid, code, layer, bridge, tunnel, oneway, maxspeed,
 * and the geometry length in degrees) is ignored.
 */
object CatalogCsv {
    class Result(val records: List<TrailRecord>, val skipped: Int, val bounds: MapArea?)

    /** Throws [IllegalArgumentException] if the file does not have the needed columns. */
    fun parse(region: String, reader: Reader): Result {
        val rows = CsvParser.rows(reader).iterator()
        require(rows.hasNext()) { "The catalog file is empty" }
        val header = rows.next().mapIndexed { index, title -> title.trim().lowercase() to index }.toMap()
        for (needed in listOf("name", "search_lat", "search_lon")) {
            require(needed in header) { "The catalog file has no \"$needed\" column" }
        }

        val records = ArrayList<TrailRecord>()
        val seen = HashMap<String, Int>()
        var skipped = 0
        var south = Double.MAX_VALUE
        var north = -Double.MAX_VALUE
        var west = Double.MAX_VALUE
        var east = -Double.MAX_VALUE

        while (rows.hasNext()) {
            val fields = rows.next()
            fun field(column: String): String = header[column]?.let { fields.getOrNull(it) }?.trim().orEmpty()

            val name = field("name")
            val lat = field("search_lat").toDoubleOrNull()
            val lon = field("search_lon").toDoubleOrNull()
            if (TrailClassifier.isJunk(name) || lat == null || lon == null ||
                lat !in -90.0..90.0 || lon !in -180.0..180.0 || (lat == 0.0 && lon == 0.0)
            ) {
                skipped++
                continue
            }

            val fclass = field("fclass").ifEmpty { "path" }.lowercase()
            val ref = field("ref").ifEmpty { null }
            val baseId = field("trail_id").ifEmpty { slug(name) }
            // A repeated id (a future catalog with several records per name) gets a suffix instead of overwriting.
            val count = seen.merge(baseId, 1, Int::plus) ?: 1
            val trailId = if (count == 1) baseId else "$baseId~$count"

            records += TrailRecord(
                uid = "$region:$trailId",
                region = region,
                trailId = trailId,
                name = name,
                searchName = SearchText.indexText(name, ref),
                lengthMiles = field("distance_miles").toDoubleOrNull()?.takeIf { it >= 0.0 } ?: 0.0,
                lat = lat,
                lon = lon,
                fclass = fclass,
                hiking = TrailClassifier.isHiking(name, fclass),
                ref = ref,
                osmId = field("osm_id").toLongOrNull(),
            )
            if (lat < south) south = lat
            if (lat > north) north = lat
            if (lon < west) west = lon
            if (lon > east) east = lon
        }
        val bounds = if (records.isEmpty()) null else MapArea(south, west, north, east)
        return Result(records, skipped, bounds)
    }

    internal fun slug(name: String): String =
        SearchText.normalize(name).replace(' ', '_').ifEmpty { "trail" }
}
