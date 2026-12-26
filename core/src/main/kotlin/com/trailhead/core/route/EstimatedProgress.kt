package com.trailhead.core.route

/**
 * Recorded distance as a whole percentage of the planned distance, capped at 100.
 * A distance estimate, not a position on the route. Null means "Progress unavailable".
 * Rounds down, so 100 appears only once the planned distance has been covered.
 */
fun estimatedProgressPercent(recordedM: Double?, plannedM: Double?): Int? {
    if (recordedM == null || !recordedM.isFinite() || recordedM < 0.0) return null
    if (plannedM == null || !plannedM.isFinite() || plannedM <= 0.0) return null
    return (recordedM / plannedM * 100.0).coerceAtMost(100.0).toInt()
}
