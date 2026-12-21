package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint

/**
 * Reads the line geometry QGIS writes as well-known text: LINESTRING (x y, x y) and MULTILINESTRING ((...), (...)),
 * with or without a Z value. Coordinates are longitude then latitude, as in every WKT file.
 */
object Wkt {
    private val PART = Regex("\\(([^()]*)\\)")

    /** Each part of the geometry as a list of points; parts with fewer than two valid points are dropped. */
    fun parseLines(text: String): List<List<GeoPoint>> {
        val upper = text.uppercase()
        if (!upper.contains("LINESTRING")) return emptyList()
        return PART.findAll(text).mapNotNull { match ->
            val points = match.groupValues[1].split(',').mapNotNull { pair ->
                val numbers = pair.trim().split(Regex("\\s+"))
                val lon = numbers.getOrNull(0)?.toDoubleOrNull()
                val lat = numbers.getOrNull(1)?.toDoubleOrNull()
                if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) GeoPoint(lat, lon) else null
            }
            points.takeIf { it.size >= 2 }
        }.toList()
    }
}
