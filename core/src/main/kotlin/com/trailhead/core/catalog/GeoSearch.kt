package com.trailhead.core.catalog

import com.trailhead.core.geo.MapArea
import com.trailhead.core.geo.TrackMath
import kotlin.math.cos

/** Distance maths for radius searches. */
object GeoSearch {
    const val MILES_PER_DEGREE_LAT = 69.0
    private const val METRES_PER_MILE = 1609.344

    /**
     * The rectangle that contains every point within [radiusMiles] of a point. The database narrows to this
     * rectangle using its index; the exact circle is then applied with [milesBetween].
     */
    fun boundingBox(lat: Double, lon: Double, radiusMiles: Double): MapArea {
        val dLat = radiusMiles / MILES_PER_DEGREE_LAT
        val dLon = radiusMiles / (69.172 * cos(Math.toRadians(lat)).coerceAtLeast(0.01))
        return MapArea(south = lat - dLat, west = lon - dLon, north = lat + dLat, east = lon + dLon)
    }

    fun milesBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
        TrackMath.distanceM(lat1, lon1, lat2, lon2) / METRES_PER_MILE
}
