package com.trailhead.core.geo

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Douglas-Peucker line thinning, so a long GPX track stays light on the map, on disk and over Bluetooth. */
object PolylineSimplifier {
    /** Indices of the points to keep: always the first and last, plus anything sticking out by more than [toleranceM]. */
    fun simplifyIndices(points: List<GeoPoint>, toleranceM: Double): List<Int> {
        val n = points.size
        if (n <= 2) return points.indices.toList()

        val lon0 = points[0].lon
        val metersPerDegLon = 111_320.0 * cos(Math.toRadians(points[0].lat))
        val x = DoubleArray(n) { (points[it].lon - lon0) * metersPerDegLon }
        val y = DoubleArray(n) { (points[it].lat - points[0].lat) * 110_540.0 }

        val keep = BooleanArray(n)
        keep[0] = true
        keep[n - 1] = true
        val pending = ArrayDeque<IntArray>()
        pending.addLast(intArrayOf(0, n - 1))
        while (pending.isNotEmpty()) {
            val (a, b) = pending.removeLast()
            var farthest = -1.0
            var farthestIndex = -1
            for (i in a + 1 until b) {
                val d = distanceToSegment(x[i], y[i], x[a], y[a], x[b], y[b])
                if (d > farthest) {
                    farthest = d
                    farthestIndex = i
                }
            }
            if (farthestIndex != -1 && farthest > toleranceM) {
                keep[farthestIndex] = true
                pending.addLast(intArrayOf(a, farthestIndex))
                pending.addLast(intArrayOf(farthestIndex, b))
            }
        }
        return keep.indices.filter { keep[it] }
    }

    /** Thins with a growing tolerance until at most [maxPoints] remain; falls back to even sampling. */
    fun limitTo(points: List<GeoPoint>, maxPoints: Int, startToleranceM: Double = 2.0): List<Int> {
        require(maxPoints >= 2) { "maxPoints must be at least 2" }
        var tolerance = startToleranceM
        var kept = simplifyIndices(points, tolerance)
        while (kept.size > maxPoints && tolerance < 2_000.0) {
            tolerance *= 1.6
            kept = simplifyIndices(points, tolerance)
        }
        if (kept.size > maxPoints) {
            val last = points.lastIndex
            kept = List(maxPoints) { (it.toDouble() * last / (maxPoints - 1)).roundToInt() }.distinct()
        }
        return kept
    }

    private fun distanceToSegment(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax
        val dy = by - ay
        val lengthSquared = dx * dx + dy * dy
        if (lengthSquared == 0.0) return hypot(px - ax, py - ay) // a closed loop: first and last are the same place
        val t = (((px - ax) * dx + (py - ay) * dy) / lengthSquared).coerceIn(0.0, 1.0)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }
}
