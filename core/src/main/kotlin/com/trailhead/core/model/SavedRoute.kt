package com.trailhead.core.model

import kotlinx.serialization.Serializable

@Serializable
data class RoutePoint(val lat: Double, val lon: Double, val ele: Double? = null)

@Serializable
data class RouteWaypoint(val lat: Double, val lon: Double, val ele: Double? = null, val name: String)

/** A route imported from a GPX file, stored on the phone. The line is already thinned for storage. */
@Serializable
data class SavedRoute(
    val id: String,
    val name: String,
    val importedAtMs: Long,
    val points: List<RoutePoint>,
    val waypoints: List<RouteWaypoint> = emptyList(),
    val distanceM: Double,
    val elevationGainM: Double,
    val elevationLossM: Double,
    /** True when the altitudes came from a coarse terrain model (trails found online) rather than a GPS recording. */
    val elevationEstimated: Boolean = false,
) {
    val hasElevation: Boolean get() = points.count { it.ele != null } >= 2

    fun summary() = RouteSummary(
        id = id,
        name = name,
        importedAtMs = importedAtMs,
        distanceM = distanceM,
        elevationGainM = elevationGainM,
        elevationLossM = elevationLossM,
        pointCount = points.size,
        hasElevation = hasElevation,
        elevationEstimated = elevationEstimated,
    )

    /** The route as track points, so the same distance and elevation-profile code can use it. */
    fun toTrackPoints(): List<TrackPoint> =
        points.map { TrackPoint(timestampMs = 0L, latitude = it.lat, longitude = it.lon, altitudeGpsM = it.ele) }
}

/** What the routes list shows, without loading every point. */
@Serializable
data class RouteSummary(
    val id: String,
    val name: String,
    val importedAtMs: Long,
    val distanceM: Double,
    val elevationGainM: Double,
    val elevationLossM: Double,
    val pointCount: Int,
    val hasElevation: Boolean,
    val elevationEstimated: Boolean = false,
)
