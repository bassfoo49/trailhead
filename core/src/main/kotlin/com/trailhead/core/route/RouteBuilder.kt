package com.trailhead.core.route

import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.PolylineSimplifier
import com.trailhead.core.geo.TrackMath
import com.trailhead.core.gpx.GpxData
import com.trailhead.core.model.RoutePoint
import com.trailhead.core.model.RouteWaypoint
import com.trailhead.core.model.SavedRoute
import com.trailhead.core.sync.WatchRoute

/** Turns a parsed GPX file into a stored route, and a stored route into the thin line the watch gets. */
object RouteBuilder {
    const val MAX_STORED_POINTS = 5_000
    const val MAX_WATCH_POINTS = 500
    private const val MAX_WAYPOINTS = 200

    /** Null when the file has no usable line (fewer than two points). */
    fun build(gpx: GpxData, fallbackName: String, id: String, nowMs: Long, elevationEstimated: Boolean = false): SavedRoute? {
        val points = gpx.points
        if (points.size < 2) return null

        // Statistics come from the full-detail points; only then is the line thinned for storage.
        var distance = 0.0
        for (i in 1 until points.size) {
            distance += TrackMath.distanceM(points[i - 1].lat, points[i - 1].lon, points[i].lat, points[i].lon)
        }
        val altitudes = points.mapNotNull { it.ele }
        val (gain, loss) = if (altitudes.size >= 2) TrackMath.elevationChange(smooth(altitudes)) else 0.0 to 0.0

        val kept = PolylineSimplifier.limitTo(points.map { GeoPoint(it.lat, it.lon) }, MAX_STORED_POINTS)
        return SavedRoute(
            id = id,
            name = gpx.name?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackName,
            importedAtMs = nowMs,
            points = kept.map { RoutePoint(points[it].lat, points[it].lon, points[it].ele) },
            waypoints = gpx.waypoints.take(MAX_WAYPOINTS).map { RouteWaypoint(it.lat, it.lon, it.ele, it.name) },
            distanceM = distance,
            elevationGainM = gain,
            elevationLossM = loss,
            elevationEstimated = elevationEstimated,
        )
    }

    /**
     * The route thinned to a few hundred points, which is plenty for a watch-sized breadcrumb.
     * Carries no section breaks: the watch does not draw planned routes.
     */
    fun forWatch(route: SavedRoute): WatchRoute {
        val geo = route.points.map { GeoPoint(it.lat, it.lon) }
        val kept = PolylineSimplifier.limitTo(geo, MAX_WATCH_POINTS, startToleranceM = 5.0)
        val flat = DoubleArray(kept.size * 2)
        kept.forEachIndexed { n, i ->
            flat[2 * n] = geo[i].lat
            flat[2 * n + 1] = geo[i].lon
        }
        return WatchRoute(name = route.name, latLon = flat, totalDistanceM = route.distanceM)
    }

    /** Moving average, so GPS altitude jitter is not counted as climbing. */
    private fun smooth(values: List<Double>, window: Int = 5): List<Double> {
        val half = window / 2
        return values.indices.map { i ->
            val from = maxOf(0, i - half)
            val to = minOf(values.lastIndex, i + half)
            (from..to).map { values[it] }.average()
        }
    }
}
