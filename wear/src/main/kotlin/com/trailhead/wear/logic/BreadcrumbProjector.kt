package com.trailhead.wear.logic

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

data class GeoPoint(val lat: Double, val lon: Double)

data class Pt(val x: Float, val y: Float)

/**
 * Fits a set of lat/lon points into a pixel box (north up, aspect ratio preserved) using a
 * local equirectangular projection. Good to well under 1% error at hiking-route scale.
 */
class BreadcrumbProjector(
    points: List<GeoPoint>,
    private val widthPx: Float,
    private val heightPx: Float,
    private val paddingPx: Float,
) {
    private val lat0: Double = if (points.isEmpty()) 0.0 else points.sumOf { it.lat } / points.size
    private val lon0: Double = if (points.isEmpty()) 0.0 else points.sumOf { it.lon } / points.size
    private val metersPerDegLon: Double = 111_320.0 * cos(Math.toRadians(lat0))

    private val minX: Double
    private val maxX: Double
    private val minY: Double
    private val maxY: Double

    init {
        if (points.isEmpty()) {
            minX = 0.0; maxX = 0.0; minY = 0.0; maxY = 0.0
        } else {
            val xs = points.map { xMeters(it.lon) }
            val ys = points.map { yMeters(it.lat) }
            minX = xs.min(); maxX = xs.max()
            minY = ys.min(); maxY = ys.max()
        }
    }

    private val scale: Double = run {
        val spanX = max(maxX - minX, MIN_SPAN_M)
        val spanY = max(maxY - minY, MIN_SPAN_M)
        min((widthPx - 2 * paddingPx) / spanX, (heightPx - 2 * paddingPx) / spanY)
    }

    fun project(lat: Double, lon: Double): Pt {
        val cx = (minX + maxX) / 2.0
        val cy = (minY + maxY) / 2.0
        return Pt(
            (widthPx / 2.0 + (xMeters(lon) - cx) * scale).toFloat(),
            (heightPx / 2.0 - (yMeters(lat) - cy) * scale).toFloat(),
        )
    }

    private fun xMeters(lon: Double) = (lon - lon0) * metersPerDegLon
    private fun yMeters(lat: Double) = (lat - lat0) * METERS_PER_DEG_LAT

    private companion object {
        const val METERS_PER_DEG_LAT = 110_540.0
        /** Stops a single point or tiny track from being zoomed to absurd scale. */
        const val MIN_SPAN_M = 50.0
    }
}
