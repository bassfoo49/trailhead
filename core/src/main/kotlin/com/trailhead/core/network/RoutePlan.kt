package com.trailhead.core.network

import com.trailhead.core.geo.TrackMath
import com.trailhead.core.model.RoutePoint
import com.trailhead.core.model.SavedRoute
import com.trailhead.core.model.SegmentRef
import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** One junction-to-junction stretch from the routing database. Points run from [fromNode] to [toNode]. */
@Serializable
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
    /** Set only for a reviewed connector: where it came from. */
    val connectorSource: String? = null,
) {
    fun touches(node: Long) = node == fromNode || node == toNode

    /** Distance of each point from [fromNode], scaled so the last equals [lengthM]. */
    private val along: DoubleArray by lazy {
        val d = DoubleArray(points.size)
        for (i in 1 until points.size) {
            d[i] = d[i - 1] + TrackMath.distanceM(points[i - 1].lat, points[i - 1].lon, points[i].lat, points[i].lon)
        }
        val total = d.lastOrNull() ?: 0.0
        if (total > 0) for (i in d.indices) d[i] *= lengthM / total
        d
    }

    fun pointAt(m: Double): RoutePoint {
        val i = along.indexOfFirst { it >= m }
        if (i == 0) return points.first()
        if (i < 0) return points.last()
        val t = (m - along[i - 1]) / (along[i] - along[i - 1])
        val a = points[i - 1]
        val b = points[i]
        return RoutePoint(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
    }

    /** The mapped geometry from [enterM] to [exitM], in that order. Nothing is invented. */
    fun slice(enterM: Double, exitM: Double): List<RoutePoint> {
        val low = minOf(enterM, exitM)
        val high = maxOf(enterM, exitM)
        val inside = points.indices.filter { along[it] > low + 0.01 && along[it] < high - 0.01 }.map { points[it] }
        val part = listOf(pointAt(low)) + inside + pointAt(high)
        return if (enterM <= exitM) part else part.asReversed()
    }

    /** Where on the segment a tapped place falls: metres from [fromNode], and how far off the line it was. */
    fun locate(lat: Double, lon: Double): Pair<Double, Double> {
        val scaleX = 111_320.0 * kotlin.math.cos(Math.toRadians(lat))
        var best = 0.0 to Double.MAX_VALUE
        for (i in 1 until points.size) {
            val ax = (points[i - 1].lon - lon) * scaleX
            val ay = (points[i - 1].lat - lat) * 111_320.0
            val dx = (points[i].lon - lon) * scaleX - ax
            val dy = (points[i].lat - lat) * 111_320.0 - ay
            val length = dx * dx + dy * dy
            val t = if (length == 0.0) 0.0 else (-(ax * dx + ay * dy) / length).coerceIn(0.0, 1.0)
            val off = kotlin.math.hypot(ax + t * dx, ay + t * dy)
            if (off < best.second) best = along[i - 1] + t * (along[i] - along[i - 1]) to off
        }
        return best
    }
}

/** Each needs its own explicit agreement before the segment is added. None of them is permission. */
enum class Confirm { PROHIBITED, RESTRICTED, CONNECTOR, DISCONNECTED }

/** The database stores coordinates as little-endian int32 pairs of latitude and longitude times 1e7. */
fun decodeCoordinates(blob: ByteArray): List<RoutePoint> {
    val ints = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
    return List(ints.limit() / 2) { RoutePoint(ints.get(2 * it) / 1e7, ints.get(2 * it + 1) / 1e7) }
}

/** A stretch of one segment, travelled from [enterM] to [exitM] (metres from the segment's first node). */
data class Leg(
    val segment: NetworkSegment,
    val enterM: Double,
    val exitM: Double,
    /** True when there is a gap between this leg and the one before. */
    val startsSection: Boolean = false,
) {
    val forward get() = exitM >= enterM
    /** Null partway along a segment: that is not a junction. */
    val startNode get() = nodeAt(enterM)
    val endNode get() = nodeAt(exitM)
    val lengthM get() = kotlin.math.abs(exitM - enterM)
    val points get() = segment.slice(enterM, exitM)
    val prohibited get() = segment.access == "prohibited"
    val againstOneway
        get() = segment.footOneway == "forward" && !forward || segment.footOneway == "backward" && forward

    private fun nodeAt(m: Double) = when {
        m <= 0.0 -> segment.fromNode
        m >= segment.lengthM -> segment.toNode
        else -> null
    }

    fun reversed() = copy(enterM = exitM, exitM = enterM)

    companion object {
        fun whole(segment: NetworkSegment, forward: Boolean, startsSection: Boolean = false) = Leg(
            segment, if (forward) 0.0 else segment.lengthM, if (forward) segment.lengthM else 0.0, startsSection,
        )
    }
}

enum class Refusal { ONLY_AT_START }

sealed interface AddResult {
    data class Added(val plan: RoutePlan) : AddResult
    data class NeedsConfirmation(val missing: List<Confirm>) : AddResult
    data class Refused(val reason: Refusal) : AddResult
}

/** A route being planned. Segments join only at shared nodes; anything else is a visible gap. */
data class RoutePlan(val networkVersion: String, val legs: List<Leg> = emptyList()) {
    val distanceM get() = legs.sumOf { it.lengthM }
    val endPoint get() = legs.lastOrNull()?.let { it.segment.pointAt(it.exitM) }

    /** [tapM] is where the segment was tapped, used to choose a direction from a point partway along it. */
    fun add(segment: NetworkSegment, confirmed: Set<Confirm> = emptySet(), tapM: Double? = null): AddResult {
        var current = legs
        var gap = false
        val last = current.lastOrNull()
        // Carrying on along the same segment from partway.
        val onward = last != null && last.endNode == null && last.segment.id == segment.id
        if (last != null && !onward && !joins(segment, last.endNode)) {
            val sectionStart = current.indexOfLast { it.startsSection }.coerceAtLeast(0)
            val first = current[sectionStart]
            when {
                !joins(segment, first.startNode) -> gap = true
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
            Confirm.CONNECTOR.takeIf { segment.connectorSource != null },
            Confirm.DISCONNECTED.takeIf { gap },
        )
        val missing = needed.filter { it !in confirmed }
        if (missing.isNotEmpty()) return AddResult.NeedsConfirmation(missing)

        val leg = when {
            onward -> {
                val from = current.last().exitM
                Leg(segment, from, if ((tapM ?: segment.lengthM) > from) segment.lengthM else 0.0)
            }
            current.isEmpty() -> Leg.whole(segment, true)
            gap -> Leg.whole(
                segment, distanceSquared(segment.points.first()) <= distanceSquared(segment.points.last()), true,
            )
            else -> Leg.whole(segment, segment.fromNode == current.last().endNode)
        }
        return AddResult.Added(copy(legs = current + leg))
    }

    private fun joins(segment: NetworkSegment, node: Long?) = node != null && segment.touches(node)

    private fun distanceSquared(p: RoutePoint): Double {
        val end = endPoint ?: return 0.0
        return TrackMath.distanceM(end.lat, end.lon, p.lat, p.lon)
    }

    /** True if the segment can be added at the active end without any confirmation. */
    fun continues(segment: NetworkSegment): Boolean {
        val last = legs.lastOrNull() ?: return false
        val touching = if (last.endNode == null) segment.id == last.segment.id else joins(segment, last.endNode)
        return touching && segment.connectorSource == null &&
            (segment.access == "allowed" || segment.access == "unknown")
    }

    /** Moves where the route begins, along its first segment. Null if that would empty or flip the leg. */
    fun startAt(m: Double): RoutePlan? {
        val leg = legs.firstOrNull() ?: return null
        val at = snap(leg.segment, m)
        val ok = if (leg.forward) at < leg.exitM - 1 else at > leg.exitM + 1
        return if (ok) copy(legs = listOf(leg.copy(enterM = at)) + legs.drop(1)) else null
    }

    /** Moves where the route ends, along its last segment. */
    fun endAt(m: Double): RoutePlan? {
        val leg = legs.lastOrNull() ?: return null
        val at = snap(leg.segment, m)
        val ok = if (leg.forward) at > leg.enterM + 1 else at < leg.enterM - 1
        return if (ok) copy(legs = legs.dropLast(1) + leg.copy(exitM = at)) else null
    }

    private fun snap(segment: NetworkSegment, m: Double) = when {
        m < SNAP_M -> 0.0
        m > segment.lengthM - SNAP_M -> segment.lengthM
        else -> m
    }

    /** Back along the last stretch, for an out-and-back from any point. */
    fun turnBack(): RoutePlan {
        val leg = legs.lastOrNull() ?: return this
        return copy(legs = legs + leg.reversed().copy(startsSection = false))
    }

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
                enterM = leg.enterM,
                exitM = leg.exitM,
                accessStatus = s.access,
                prohibitedOverride = leg.prohibited,
                connectorSource = s.connectorSource,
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

    private companion object {
        /** An end this close to a junction is taken to mean the junction. */
        const val SNAP_M = 10.0
    }
}
