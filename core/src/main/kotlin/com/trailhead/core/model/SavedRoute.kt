package com.trailhead.core.model

import kotlinx.serialization.Serializable

@Serializable
data class RoutePoint(val lat: Double, val lon: Double, val ele: Double? = null)

@Serializable
data class RouteWaypoint(val lat: Double, val lon: Double, val ele: Double? = null, val name: String)

/**
 * One stretch of the network used by a planned route, in travel order. A record of where the
 * geometry came from: the saved points stay authoritative and never depend on these ids.
 */
@Serializable
data class SegmentRef(
    /** The routing database build the ids belong to. */
    val networkVersion: String,
    val segmentId: String,
    val wayId: Long,
    val fromNode: Long,
    val toNode: Long,
    /** Portion used, in metres from [fromNode]. [exitM] below [enterM] means travelled toward [fromNode]. */
    val enterM: Double,
    val exitM: Double,
    /** The database's access status when the route was planned. */
    val accessStatus: String,
    /** The user explicitly included a prohibited segment. Not permission. */
    val prohibitedOverride: Boolean = false,
    /** Set only for a reviewed connector: where it came from. Null means the primary OSM layer. */
    val connectorSource: String? = null,
    /** Where this stretch lies in the saved points, inclusive. -1 in routes saved before these were kept. */
    val firstPoint: Int = -1,
    val lastPoint: Int = -1,
)

/** A route stored on the phone. The line is already thinned for storage. */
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
    /** Indices in [points] where a new, disconnected section begins. Empty means one continuous line. */
    val sectionStarts: List<Int> = emptyList(),
    /** Empty for imported routes. */
    val segments: List<SegmentRef> = emptyList(),
) {
    /** The points split at the section breaks. Nothing is drawn or measured between sections. */
    fun sections(): List<List<RoutePoint>> {
        if (points.isEmpty()) return emptyList()
        val starts = sectionStarts.filter { it > 0 && it < points.size }.distinct().sorted()
        return (listOf(0) + starts + points.size).zipWithNext { from, to -> points.subList(from, to) }
    }

    /** Stretches the user included despite prohibited access, to be marked wherever the route is shown. */
    fun prohibitedParts(): List<List<RoutePoint>> = segments
        .filter { it.prohibitedOverride && it.firstPoint >= 0 && it.lastPoint < points.size && it.firstPoint < it.lastPoint }
        .map { points.subList(it.firstPoint, it.lastPoint + 1) }

    val hasGaps get() = sections().size > 1
    val hasProhibited get() = segments.any { it.prohibitedOverride }

    /** A single flat line would hide a gap or a prohibited stretch, so such geometry stays off the watch. */
    val safeAsFlatLine get() = !hasGaps && !hasProhibited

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
        hasGaps = hasGaps,
        hasProhibited = hasProhibited,
        planned = segments.isNotEmpty(),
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
    /** Null in summaries written before these were kept. */
    val hasGaps: Boolean? = null,
    val hasProhibited: Boolean? = null,
    /** Planned on the network, so it can be edited. Null in older summaries. */
    val planned: Boolean? = null,
)
