package com.trailhead.core.geo

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/** A rectangular map area in degrees. Areas that cross the antimeridian are not supported. */
data class MapArea(val south: Double, val west: Double, val north: Double, val east: Double)

/** Web Mercator (slippy map) tile arithmetic, used to size an offline download before it starts. */
object TileMath {
    private const val MAX_LAT = 85.05112878

    fun tileX(lon: Double, zoom: Int): Int {
        val n = 1 shl zoom
        return floor((lon.coerceIn(-180.0, 180.0) + 180.0) / 360.0 * n).toInt().coerceIn(0, n - 1)
    }

    fun tileY(lat: Double, zoom: Int): Int {
        val n = 1 shl zoom
        val rad = Math.toRadians(lat.coerceIn(-MAX_LAT, MAX_LAT))
        val y = (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n
        return floor(y).toInt().coerceIn(0, n - 1)
    }

    /** Number of tiles covering [area] at one zoom level. */
    fun tilesAtZoom(area: MapArea, zoom: Int): Long {
        val columns = tileX(area.east, zoom) - tileX(area.west, zoom) + 1
        val rows = tileY(area.south, zoom) - tileY(area.north, zoom) + 1
        return columns.toLong().coerceAtLeast(0L) * rows.toLong().coerceAtLeast(0L)
    }

    /** Total tiles for every zoom level from [minZoom] to [maxZoom], inclusive. */
    fun tileCount(area: MapArea, minZoom: Int, maxZoom: Int): Long =
        (minZoom..maxZoom).sumOf { tilesAtZoom(area, it) }
}
