package com.trailhead.core.sync

import kotlinx.serialization.Serializable

/**
 * Which hike the watch's planned distance belongs to. A value serves at most one hike.
 * Hikes are identified by their start time.
 */
@Serializable
data class ProgressSlot(
    val planned: PlannedDistance? = null,
    /** Null until a hike uses the value. */
    val hikeStartedAtMs: Long? = null,
    /** The last Follow already used up, so a redelivery cannot bring it back. */
    val spentFollowId: String? = null,
) {
    /** [currentHikeStartedAtMs] is null when no hike is in progress. */
    fun received(value: PlannedDistance, currentHikeStartedAtMs: Long?): ProgressSlot = when (value.followId) {
        planned?.followId, spentFollowId -> this
        else -> copy(planned = value, hikeStartedAtMs = currentHikeStartedAtMs)
    }

    fun hikeStarted(startedAtMs: Long): ProgressSlot = when (hikeStartedAtMs) {
        null -> if (planned == null) this else copy(hikeStartedAtMs = startedAtMs)
        startedAtMs -> this
        else -> cleared() // left over from a hike that never ended properly
    }

    /** The hike failed to start, so the value is still unused. */
    fun hikeAborted(): ProgressSlot = copy(hikeStartedAtMs = null)

    fun hikeEnded(): ProgressSlot = if (hikeStartedAtMs == null) this else cleared()

    /** The hike is over, or the phone stopped following. */
    fun cleared(): ProgressSlot = ProgressSlot(spentFollowId = planned?.followId ?: spentFollowId)

    fun distanceFor(currentHikeStartedAtMs: Long?): Double? =
        planned?.distanceM?.takeIf { hikeStartedAtMs != null && hikeStartedAtMs == currentHikeStartedAtMs }
}
