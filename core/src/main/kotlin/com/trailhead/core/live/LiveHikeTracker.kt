package com.trailhead.core.live

import com.trailhead.core.geo.ProfilePoint
import com.trailhead.core.geo.TrackMath
import com.trailhead.core.model.ExerciseState
import com.trailhead.core.model.TrackPoint
import com.trailhead.core.model.WatchTelemetry

enum class HikePhase {
    /** No hike is being tracked. */
    NONE,

    /** Preparing, active or paused on the watch. */
    ACTIVE,

    /** The watch reported the hike as ended. */
    ENDED,
}

/**
 * Builds the phone's live view of a hike (track and elevation profile) from the telemetry stream.
 * Not thread-safe: callers must serialize access.
 */
class LiveHikeTracker(
    private val maxTrackPoints: Int = 2_000,
    private val maxProfilePoints: Int = 600,
    private val minTrackSpacingM: Double = 3.0,
    private val minProfileSpacingM: Double = 5.0,
) {
    data class Snapshot(
        val telemetry: WatchTelemetry? = null,
        val phase: HikePhase = HikePhase.NONE,
        val track: List<TrackPoint> = emptyList(),
        val profile: List<ProfilePoint> = emptyList(),
    )

    var snapshot: Snapshot = Snapshot()
        private set

    private var lastElapsedMs = 0L
    private var lastProfileDistanceM: Double? = null

    fun onTelemetry(t: WatchTelemetry): Snapshot {
        val phase = phaseOf(t.exerciseState)
        var current = snapshot

        // A new hike starts when we go from "not active" to active, or the hike clock jumps backwards.
        val startedNew = phase == HikePhase.ACTIVE &&
            (current.phase != HikePhase.ACTIVE || t.elapsedMovingMs + RESTART_TOLERANCE_MS < lastElapsedMs)
        if (startedNew) {
            current = Snapshot()
            lastProfileDistanceM = null
        }
        lastElapsedMs = t.elapsedMovingMs

        var track = current.track
        var profile = current.profile
        if (t.exerciseState == ExerciseState.ACTIVE) { // paused time is not recorded
            track = withPoint(track, t)
            profile = withProfilePoint(profile, t)
        }
        snapshot = Snapshot(telemetry = t, phase = phase, track = track, profile = profile)
        return snapshot
    }

    /** Marks the hike finished without a final packet from the watch, keeping its track and numbers. */
    fun markEnded() {
        val s = snapshot
        if (s.phase != HikePhase.ACTIVE) return
        snapshot = s.copy(
            phase = HikePhase.ENDED,
            telemetry = s.telemetry?.copy(exerciseState = ExerciseState.ENDED),
        )
    }

    /** Forgets a finished hike once the user has dealt with it. */
    fun clearEnded() {
        if (snapshot.phase == HikePhase.ENDED) {
            snapshot = Snapshot()
            lastProfileDistanceM = null
        }
    }

    fun reset() {
        snapshot = Snapshot()
        lastElapsedMs = 0L
        lastProfileDistanceM = null
    }

    private fun phaseOf(state: ExerciseState) = when (state) {
        ExerciseState.PREPARING, ExerciseState.ACTIVE, ExerciseState.PAUSED -> HikePhase.ACTIVE
        ExerciseState.ENDING, ExerciseState.ENDED -> HikePhase.ENDED
        ExerciseState.IDLE -> HikePhase.NONE
    }

    private fun withPoint(track: List<TrackPoint>, t: WatchTelemetry): List<TrackPoint> {
        val lat = t.latitude ?: return track
        val lon = t.longitude ?: return track
        val point = TrackPoint(
            timestampMs = t.timestampMs,
            latitude = lat,
            longitude = lon,
            altitudeBaroM = t.baroAltitudeM,
            heartRateBpm = t.heartRateBpm,
        )
        val last = track.lastOrNull()
        if (last != null && TrackMath.distanceM(last, point) < minTrackSpacingM) return track
        return appendCapped(track, point, maxTrackPoints)
    }

    private fun withProfilePoint(profile: List<ProfilePoint>, t: WatchTelemetry): List<ProfilePoint> {
        val altitude = t.baroAltitudeM?.takeIf { it.isFinite() } ?: return profile
        val last = lastProfileDistanceM
        if (last != null && t.distanceM < last + minProfileSpacingM) return profile
        lastProfileDistanceM = t.distanceM
        return appendCapped(profile, ProfilePoint(t.distanceM, altitude), maxProfilePoints)
    }

    /** When full, keep every other item (shape is preserved) and append the newest. */
    private fun <T> appendCapped(list: List<T>, item: T, max: Int): List<T> {
        val base = if (list.size >= max) list.filterIndexed { i, _ -> i % 2 == 0 } else list
        return base + item
    }

    private companion object {
        const val RESTART_TOLERANCE_MS = 30_000L
    }
}
