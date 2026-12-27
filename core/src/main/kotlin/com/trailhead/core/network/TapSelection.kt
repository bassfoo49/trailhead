package com.trailhead.core.network

import kotlin.math.hypot

/** A segment near a tap, [distanceDp] from the finger on screen. */
data class TapCandidate(val id: String, val distanceDp: Double, val continues: Boolean = false)

/**
 * How much farther the runner-up must be before the nearest segment is taken without asking. About the accuracy of a
 * fingertip on a line: at a junction every path is within this of the tap, a few dp along one path it is not.
 */
const val TAP_CLEAR_MARGIN_DP = 6.0

/**
 * One result means "take it". Several mean the tap cannot tell them apart. Only distance decides who is in; being
 * connected to the route only puts a candidate higher in the list, so a disconnected choice is never overridden.
 */
fun plausibleTaps(candidates: List<TapCandidate>): List<TapCandidate> {
    val nearest = candidates.minOfOrNull { it.distanceDp } ?: return emptyList()
    return candidates.filter { it.distanceDp - nearest < TAP_CLEAR_MARGIN_DP }
        .sortedWith(compareByDescending<TapCandidate> { it.continues }.thenBy { it.distanceDp })
}

/** Distance from a point to a line given as screen coordinates. */
fun distanceToPolyline(x: Double, y: Double, line: List<Pair<Double, Double>>): Double {
    if (line.size == 1) return hypot(line[0].first - x, line[0].second - y)
    var best = Double.MAX_VALUE
    for (i in 1 until line.size) {
        val ax = line[i - 1].first - x
        val ay = line[i - 1].second - y
        val dx = line[i].first - x - ax
        val dy = line[i].second - y - ay
        val length = dx * dx + dy * dy
        val t = if (length == 0.0) 0.0 else (-(ax * dx + ay * dy) / length).coerceIn(0.0, 1.0)
        best = minOf(best, hypot(ax + t * dx, ay + t * dy))
    }
    return best
}
