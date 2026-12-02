package com.trailhead.core.osm

import java.util.Locale
import kotlin.math.cos

/**
 * Builds Overpass QL queries for the public OpenStreetMap query service.
 *
 * That service is shared and slow under load, so queries are written the cheap way:
 *  - exact tag values (which it can look up in an index) come first, pattern matches and exclusions after;
 *  - the area is a rectangle, not a circle (a circle makes it measure distances to every candidate, and for
 *    route relations it must first work out the geometry of each one);
 *  - a trail's line is fetched by the ids the search already returned, which needs no searching at all.
 */
object OverpassQueries {
    private val ROUTE_TYPES = listOf("hiking", "foot")
    private val PATH_TYPES = listOf("path", "footway", "track", "bridleway")
    private const val PATH_REGEX = "^(path|footway|track|bridleway)$"

    // Not pavements, crossings or private land.
    private const val PATH_EXCLUSIONS =
        "[\"footway\"!=\"sidewalk\"][\"footway\"!=\"crossing\"][\"access\"!=\"private\"][\"access\"!=\"no\"]"

    /** Named hiking routes and paths within a square, [halfSizeM] metres from the point to each side. */
    fun nearby(lat: Double, lon: Double, halfSizeM: Int): String {
        val box = box(lat, lon, halfSizeM)
        return "[out:json][timeout:25];\n(\n" +
            statements("[\"name\"]", box, box) +
            ");\nout tags center 300;"
    }

    /**
     * Routes and paths whose name contains every one of [terms] (or, with [matchAll] false, any one of them),
     * in any case. Paths are searched in a smaller square than routes: there are far more of them.
     */
    fun search(terms: List<String>, lat: Double, lon: Double, routeHalfSizeM: Int, pathHalfSizeM: Int, matchAll: Boolean): String {
        val nameFilter = if (matchAll) {
            terms.joinToString("") { "[\"name\"~\"${regexLiteral(it)}\",i]" }
        } else {
            "[\"name\"~\"${terms.joinToString("|") { regexLiteral(it) }}\",i]"
        }
        return "[out:json][timeout:30];\n(\n" +
            statements(nameFilter, box(lat, lon, routeHalfSizeM), box(lat, lon, pathHalfSizeM)) +
            ");\nout tags center 400;"
    }

    /** Every piece of one hiking route, with its line. */
    fun routeGeometry(relationId: Long): String =
        "[out:json][timeout:30];\nrelation($relationId);\nout geom;"

    /** The lines of specific ways, fetched by id: quick however busy the service is. */
    fun pathsById(ids: List<Long>): String {
        require(ids.isNotEmpty()) { "No ways to fetch" }
        return "[out:json][timeout:20];\nway(id:${ids.joinToString(",")});\nout geom;"
    }

    /** The named path's other pieces inside a rectangle, to complete a trail that was found piece by piece. */
    fun pathsNamedIn(name: String, south: Double, west: Double, north: Double, east: Double): String =
        "[out:json][timeout:25];\nway[\"name\"=\"${quoted(name)}\"][\"highway\"~\"$PATH_REGEX\"]" +
            "(${coord(south)},${coord(west)},${coord(north)},${coord(east)});\nout geom;"

    /** A value inside an Overpass string literal. */
    fun quoted(text: String): String = text.replace("\\", "\\\\").replace("\"", "\\\"")

    /** Text to match literally inside a regular-expression string literal. */
    fun regexLiteral(term: String): String =
        quoted(term.trim().replace(Regex("""[.^$*+?()\[\]{}|\\]""")) { "\\" + it.value })

    /** One union member per route type and per path type, each with the exact-value filter first. */
    private fun statements(nameFilter: String, routeBox: String, pathBox: String): String = buildString {
        for (type in ROUTE_TYPES) append("  relation[\"route\"=\"$type\"]$nameFilter$routeBox;\n")
        for (type in PATH_TYPES) append("  way[\"highway\"=\"$type\"]$nameFilter$PATH_EXCLUSIONS$pathBox;\n")
    }

    /** "(south,west,north,east)" for a square around a point. */
    private fun box(lat: Double, lon: Double, halfSizeM: Int): String {
        val dLat = halfSizeM / 110_540.0
        val dLon = halfSizeM / (111_320.0 * cos(Math.toRadians(lat)).coerceAtLeast(0.01))
        return "(${coord(lat - dLat)},${coord(lon - dLon)},${coord(lat + dLat)},${coord(lon + dLon)})"
    }

    private fun coord(v: Double) = String.format(Locale.US, "%.5f", v)
}
