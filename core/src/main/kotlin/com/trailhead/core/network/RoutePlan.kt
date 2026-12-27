package com.trailhead.core.network

import com.trailhead.core.geo.TrackMath
import com.trailhead.core.model.RoutePoint
import com.trailhead.core.model.SavedRoute
import com.trailhead.core.model.SegmentRef
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** One junction-to-junction stretch from the routing database. Points run from [fromNode] to [toNode]. */
data class NetworkSegment(
    val id: String,
    val wayId: Long,
    val fromNode: Long,
    val toNode: Long,
    val lengthM: Double,
    val points: List<RoutePoint>,
    val access: String,
    val highway: String,
    val name: String? = null,
    /** "forward", "backward" or null. */
    val footOneway: String? = null,
) {
    fun touches(node: Long) = node == fromNode || node == toNode
}

/** Each needs its own explicit agreement before the segment is added. None of them is permission. */
enum class Confirm { PROHIBITED, RESTRICTED, DISCONNECTED }

/** The database stores coordinates as little-endian int32 pairs of latitude and longitude times 1e7. */
fun decodeCoordinates(blob: ByteArray): List<RoutePoint> {
    val ints = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
    return List(ints.limit() / 2) { RoutePoint(ints.get(2 * it) / 1e7, ints.get(2 * it + 1) / 1e7) }
}

data class Leg(
    val segment: NetworkSegment,
    val forward: Boolean,
    /** True when there is a gap between this leg and the one before. */
    val startsSection: Boolean = false,
) {
    val startNode get() = if (forward) segment.fromNode else segment.toNode
    val endNode get() = if (forward) segment.toNode else segment.fromNode
    val points get() = if (forward) segment.points else segment.points.asReversed()
    val prohibited get() = segment.access == "prohibited"
    val againstOneway
        get() = segment.footOneway == "forward" && !forward || segment.footOneway == "backward" && forward

    fun reversed() = copy(forward = !forward)
}

enum class Refusal { ONLY_AT_START }

sealed interface AddResult {
    data class Added(val plan: RoutePlan) : AddResult
    data class NeedsConfirmation(val missing: List<Confirm>) : AddResult
    data class Refused(val reason: Refusal) : AddResult
}

/** A route being planned. Segments join only at shared nodes; anything else is a visible gap. */
data class RoutePlan(val networkVersion: String, val legs: List<Leg> = emptyList()) {
    val distanceM get() = legs.sumOf { it.segment.lengthM }
    val endPoint get() = legs.lastOrNull()?.points?.last()

    fun add(segment: NetworkSegment, confirmed: Set<Confirm> = emptySet()): AddResult {
        var current = legs
        var gap = false
        if (current.isNotEmpty() && !segment.touches(current.last().endNode)) {
            val sectionStart = current.indexOfLast { it.startsSection }.coerceAtLeast(0)
            val first = current[sectionStart]
            when {
                !segment.touches(first.startNode) -> gap = true
                // With one segment in the section its direction is still open, so turn it to meet the second.
                sectionStart == current.lastIndex -> current = current.dropLast(1) + first.reversed()
                else -> return AddResult.Refused(Refusal.ONLY_AT_START)
            }
        }
        val needed = listOfNotNull(
            when (segment.access) {
                "allowed", "unknown" -> null
                "prohibited" -> Confirm.PROHIBITED
                else -> Confirm.RESTRICTED
            },
            Confirm.DISCONNECTED.takeIf { gap },
        )
        val missing = needed.filter { it !in confirmed }
        if (missing.isNotEmpty()) return AddResult.NeedsConfirmation(missing)

        val forward = when {
            current.isEmpty() -> true
            gap -> distanceSquared(segment.points.first()) <= distanceSquared(segment.points.last())
            else -> segment.fromNode == current.last().endNode
        }
        return AddResult.Added(copy(legs = current + Leg(segment, forward, startsSection = gap)))
    }

    private fun distanceSquared(p: RoutePoint): Double {
        val end = endPoint ?: return 0.0
        return TrackMath.distanceM(end.lat, end.lon, p.lat, p.lon)
    }

    /** True if the segment can be added at the active end without any confirmation. */
    fun continues(segment: NetworkSegment) = legs.isNotEmpty() && segment.touches(legs.last().endNode) &&
        (segment.access == "allowed" || segment.access == "unknown")

    fun undo() = copy(legs = legs.dropLast(1))

    /** Walks the route the other way, which also moves the active end. Gaps stay where they are. */
    fun reversed() = copy(
        legs = legs.indices.reversed().map { i ->
            legs[i].reversed().copy(startsSection = i < legs.lastIndex && legs[i + 1].startsSection)
        }
    )

    private class Geometry(val points: List<RoutePoint>, val sectionStarts: List<Int>, val ranges: List<IntRange>)

    private fun geometry(): Geometry {
        val points = mutableListOf<RoutePoint>()
        val starts = mutableListOf<Int>()
        val ranges = legs.mapIndexed { i, leg ->
            val newSection = i == 0 || leg.startsSection
            if (leg.startsSection && i > 0) starts += points.size
            val first = if (newSection) points.size else points.lastIndex
            points += if (newSection) leg.points else leg.points.drop(1) // the shared node appears once
            first..points.lastIndex
        }
        return Geometry(points, starts, ranges)
    }

    fun points(): List<RoutePoint> = geometry().points

    /** Null while there is nothing to save. The network carries no elevation. */
    fun toSavedRoute(id: String, name: String, nowMs: Long): SavedRoute? {
        val g = geometry()
        if (g.points.size < 2) return null
        val refs = legs.mapIndexed { i, leg ->
            val s = leg.segment
            SegmentRef(
                networkVersion, s.id, s.wayId, s.fromNode, s.toNode,
                enterM = if (leg.forward) 0.0 else s.lengthM,
                exitM = if (leg.forward) s.lengthM else 0.0,
                accessStatus = s.access,
                prohibitedOverride = leg.prohibited,
                firstPoint = g.ranges[i].first,
                lastPoint = g.ranges[i].last,
            )
        }
        val route = SavedRoute(
            id = id, name = name, importedAtMs = nowMs, points = g.points,
            distanceM = 0.0, elevationGainM = 0.0, elevationLossM = 0.0,
            sectionStarts = g.sectionStarts, segments = refs,
        )
        val distance = TrackMath.cumulativeDistancesM(route.toTrackPoints(), g.sectionStarts).last()
        return route.copy(distanceM = distance)
    }
}
