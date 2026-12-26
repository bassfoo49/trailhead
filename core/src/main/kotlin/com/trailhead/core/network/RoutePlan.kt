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

    /** Unknown access is selectable but is not permission. Other values wait for the warning step. */
    val selectable get() = access == "allowed" || access == "unknown"
}

/** The database stores coordinates as little-endian int32 pairs of latitude and longitude times 1e7. */
fun decodeCoordinates(blob: ByteArray): List<RoutePoint> {
    val ints = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
    return List(ints.limit() / 2) { RoutePoint(ints.get(2 * it) / 1e7, ints.get(2 * it + 1) / 1e7) }
}

data class Leg(val segment: NetworkSegment, val forward: Boolean) {
    val startNode get() = if (forward) segment.fromNode else segment.toNode
    val endNode get() = if (forward) segment.toNode else segment.fromNode
    val points get() = if (forward) segment.points else segment.points.asReversed()
    val againstOneway
        get() = segment.footOneway == "forward" && !forward || segment.footOneway == "backward" && forward

    fun reversed() = copy(forward = !forward)
}

enum class Refusal { ACCESS, NOT_CONNECTED, ONLY_AT_START }

sealed interface AddResult {
    data class Added(val plan: RoutePlan) : AddResult
    data class Refused(val reason: Refusal) : AddResult
}

/** A connected route being planned. Segments join only at shared nodes. */
data class RoutePlan(val networkVersion: String, val legs: List<Leg> = emptyList()) {
    val distanceM get() = legs.sumOf { it.segment.lengthM }
    val endPoint get() = legs.lastOrNull()?.points?.last()

    fun add(segment: NetworkSegment): AddResult {
        if (!segment.selectable) return AddResult.Refused(Refusal.ACCESS)
        var current = legs
        if (current.isNotEmpty()) {
            if (!segment.touches(current.last().endNode)) {
                val first = current.first()
                if (!segment.touches(first.startNode)) return AddResult.Refused(Refusal.NOT_CONNECTED)
                // With one segment its direction is still open, so turn it to meet the second.
                if (current.size > 1) return AddResult.Refused(Refusal.ONLY_AT_START)
                current = listOf(first.reversed())
            }
        }
        val forward = current.isEmpty() || segment.fromNode == current.last().endNode
        return AddResult.Added(copy(legs = current + Leg(segment, forward)))
    }

    fun continues(segment: NetworkSegment) =
        segment.selectable && legs.isNotEmpty() && segment.touches(legs.last().endNode)

    fun undo() = copy(legs = legs.dropLast(1))

    /** Walks the route the other way, which also moves the active end. */
    fun reversed() = copy(legs = legs.asReversed().map { it.reversed() })

    fun points(): List<RoutePoint> = buildList {
        legs.forEachIndexed { i, leg -> addAll(if (i == 0) leg.points else leg.points.drop(1)) }
    }

    /** Null while there is nothing to save. The network carries no elevation. */
    fun toSavedRoute(id: String, name: String, nowMs: Long): SavedRoute? {
        val points = points()
        if (points.size < 2) return null
        var distance = 0.0
        for (i in 1 until points.size) {
            distance += TrackMath.distanceM(points[i - 1].lat, points[i - 1].lon, points[i].lat, points[i].lon)
        }
        return SavedRoute(
            id = id, name = name, importedAtMs = nowMs, points = points,
            distanceM = distance, elevationGainM = 0.0, elevationLossM = 0.0,
            segments = legs.map {
                val s = it.segment
                SegmentRef(
                    networkVersion, s.id, s.wayId, s.fromNode, s.toNode,
                    enterM = if (it.forward) 0.0 else s.lengthM,
                    exitM = if (it.forward) s.lengthM else 0.0,
                    accessStatus = s.access,
                )
            },
        )
    }
}
