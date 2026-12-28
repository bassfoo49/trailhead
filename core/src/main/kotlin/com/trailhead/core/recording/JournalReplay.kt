package com.trailhead.core.recording

import com.trailhead.core.geo.TrackMath
import com.trailhead.core.model.GapReason
import com.trailhead.core.model.HikePackage
import com.trailhead.core.model.HikeSummary
import com.trailhead.core.model.TrackGap
import com.trailhead.core.recording.JournalRecord as R

/** Turns a journal into the hike package, the same way for finished and interrupted hikes. */
object JournalReplay {
    private const val MIN_DISTANCE_M = 10.0

    sealed class Result {
        data class Built(val pkg: HikePackage) : Result()
        object NothingToKeep : Result()
        /** The journal must be kept: it has no header or was written by a newer version. */
        object Unreadable : Result()
    }

    fun build(journal: Journal.Contents, fallbackTitle: String): Result {
        val header = journal.header ?: return Result.Unreadable
        if (header.version > Journal.VERSION) return Result.Unreadable
        val records = journal.records

        val track = records.filterIsInstance<R.Point>().map { it.point }
            .sortedBy { it.timestampMs }.distinctBy { it.timestampMs }
        val totals = records.filterIsInstance<R.Totals>().lastOrNull()
        // Without saved totals, only distance can be measured from what was recorded.
        val distance = totals?.distanceM ?: TrackMath.totalDistanceM(track)
        if (track.isEmpty() && distance < MIN_DISTANCE_M) return Result.NothingToKeep

        val gaps = ArrayList<TrackGap>()
        var latest = header.startedAtMs
        var pausedAt: Long? = null
        for (r in records) {
            if (r is R.Pause) {
                val since = pausedAt
                if (r.paused && since == null) pausedAt = r.atMs
                if (!r.paused && since != null) {
                    gaps += TrackGap(since, r.atMs, GapReason.PAUSED)
                    pausedAt = null
                }
            }
            if (r is R.Rejoined) gaps += TrackGap(latest, r.atMs, GapReason.INTERRUPTED)
            latest = maxOf(latest, timeOf(r))
        }

        val end = records.filterIsInstance<R.End>().lastOrNull()
        val summary = HikeSummary(
            id = header.hikeId,
            title = end?.title ?: fallbackTitle,
            startedAtMs = header.startedAtMs,
            endedAtMs = end?.endedAtMs ?: latest,
            distanceM = distance,
            movingTimeMs = totals?.movingTimeMs ?: 0L,
            elevationGainM = totals?.elevationGainM ?: 0.0,
            elevationLossM = 0.0,
            maxHeartRateBpm = totals?.peakHeartRateBpm,
            avgHeartRateBpm = totals?.avgHeartRateBpm,
            steps = totals?.steps ?: 0L,
            activeCaloriesKcal = totals?.activeKcal ?: 0.0,
            maxPressureDropHpa = totals?.maxPressureDropHpa,
            incomplete = end == null || journal.damaged > 0,
        )
        return Result.Built(
            HikePackage(
                summary = summary,
                track = track,
                waypoints = records.filterIsInstance<R.Pin>().map { it.pin }.distinctBy { it.id },
                telemetrySamples = records.filterIsInstance<R.Sample>().map { it.sample },
                gaps = gaps,
                damagedRecords = journal.damaged,
            ),
        )
    }

    private fun timeOf(r: R): Long = when (r) {
        is R.Header -> r.startedAtMs
        is R.Point -> r.point.timestampMs
        is R.Sample -> r.sample.timestampMs
        is R.Pin -> r.pin.timestampMs
        is R.Pause -> r.atMs
        is R.Rejoined -> r.atMs
        is R.Gps -> r.atMs
        is R.Totals -> r.atMs
        is R.End -> r.endedAtMs
    }
}
