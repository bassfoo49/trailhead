package com.trailhead.wear.service

import com.trailhead.core.recording.JournalRecord
import com.trailhead.core.gpx.GpxWriter
import com.trailhead.core.model.ExerciseState
import com.trailhead.core.model.HikePackage
import com.trailhead.core.model.HikeSummary
import com.trailhead.core.model.TrackPoint
import com.trailhead.core.model.WatchTelemetry
import com.trailhead.core.model.Waypoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/**
 * Records the hike (track, pins, decimated telemetry, heart-rate stats) so the finished hike can be
 * bundled for the phone. It is fed by [ExerciseService], so it keeps recording with the UI closed.
 */
class HikeRecorder(
    private val maxTrackPoints: Int = 3_000,
    private val maxSamples: Int = 1_500,
) {
    data class Recording(
        val startedAtMs: Long = 0L,
        val track: List<TrackPoint> = emptyList(),
        val waypoints: List<Waypoint> = emptyList(),
        val samples: List<WatchTelemetry> = emptyList(),
        val hrSum: Long = 0L,
        val hrCount: Int = 0,
        val hrMax: Int = 0,
        /** Largest pressure fall seen during the hike, as a positive number of hPa. */
        val maxPressureDropHpa: Float? = null,
    ) {
        val avgHeartRateBpm: Int? get() = if (hrCount > 0) (hrSum / hrCount).toInt() else null
        val peakHeartRateBpm: Int? get() = hrMax.takeIf { it > 0 }
    }

    private val _recording = MutableStateFlow(Recording())
    val recording: StateFlow<Recording> = _recording.asStateFlow()

    /** Receives everything kept, so it can be journaled. */
    var sink: ((JournalRecord) -> Unit)? = null

    private val pauses = mutableListOf<LongRange>()
    private var pausedAtMs: Long? = null
    private var lastSampleMs = NONE

    fun reset(startedAtMs: Long = 0L) {
        _recording.value = Recording(startedAtMs = startedAtMs)
        sink = null
        pauses.clear()
        pausedAtMs = null
        lastSampleMs = NONE
    }

    /** Rebuilds a rejoined hike from its journal. Call before [sink] is set, so nothing is re-written. */
    fun restore(records: List<JournalRecord>) {
        addPoints(records.filterIsInstance<JournalRecord.Point>().map { it.point })
        records.forEach {
            if (it is JournalRecord.Pause) setPaused(it.paused, it.atMs)
            if (it is JournalRecord.Pin) addWaypoint(it.pin)
        }
        val totals = records.filterIsInstance<JournalRecord.Totals>().lastOrNull() ?: return
        // The average is kept as if one reading had been taken for each second already moved.
        val count = if (totals.avgHeartRateBpm != null) (totals.movingTimeMs / 1000).toInt() else 0
        _recording.update {
            it.copy(
                hrSum = (totals.avgHeartRateBpm ?: 0).toLong() * count,
                hrCount = count,
                hrMax = totals.peakHeartRateBpm ?: 0,
                maxPressureDropHpa = totals.maxPressureDropHpa,
            )
        }
    }

    /** Call about once per second. Only an ACTIVE hike records; paused time is skipped. */
    fun record(s: ExerciseSnapshot, telemetry: WatchTelemetry, takePoint: Boolean = true) {
        if (s.state != ExerciseState.ACTIVE) return
        val nowMs = telemetry.timestampMs
        val lat = s.latitude
        val lon = s.longitude

        val takeSample = lastSampleMs == NONE || nowMs - lastSampleMs >= SAMPLE_INTERVAL_MS
        val hr = s.heartRateBpm
        val fall = s.storm?.deltaHpa?.takeIf { it < 0 }?.let { (-it).toFloat() }

        _recording.update { r ->
            r.copy(
                startedAtMs = if (r.startedAtMs == 0L) nowMs else r.startedAtMs,
                samples = if (takeSample) appendCapped(r.samples, telemetry, maxSamples) else r.samples,
                hrSum = if (hr != null) r.hrSum + hr else r.hrSum,
                hrCount = if (hr != null) r.hrCount + 1 else r.hrCount,
                hrMax = if (hr != null) maxOf(r.hrMax, hr) else r.hrMax,
                maxPressureDropHpa = if (fall != null) maxOf(r.maxPressureDropHpa ?: 0f, fall) else r.maxPressureDropHpa,
            )
        }
        if (takeSample) {
            lastSampleMs = nowMs
            sink?.invoke(JournalRecord.Sample(telemetry))
        }
        if (takePoint && lat != null && lon != null) {
            addPoints(listOf(TrackPoint(
                timestampMs = nowMs, latitude = lat, longitude = lon,
                altitudeGpsM = s.gpsAltitudeM, altitudeBaroM = s.baroAltitudeM,
                horizontalAccuracyM = s.horizontalAccuracyM, speedMps = s.speedMps?.toFloat(),
                heartRateBpm = s.heartRateBpm,
            )))
        }
    }

    /** Times are when Health Services changed state, so late samples are judged correctly. */
    fun setPaused(paused: Boolean, atMs: Long) {
        val since = pausedAtMs
        if (paused && since == null) {
            pausedAtMs = atMs
            sink?.invoke(JournalRecord.Pause(true, atMs))
        }
        if (!paused && since != null) {
            pauses += since..atMs
            pausedAtMs = null
            sink?.invoke(JournalRecord.Pause(false, atMs))
        }
    }

    /**
     * Adds GPS samples by their own time. Duplicates and samples closer than the interval to a kept
     * point are skipped; late ones are inserted in order. Returns how many were kept.
     */
    fun addPoints(points: List<TrackPoint>): Int {
        var kept = 0
        var track = _recording.value.track
        for (p in points.sortedBy { it.timestampMs }) {
            val t = p.timestampMs
            if (pauses.any { t > it.first && t < it.last } || pausedAtMs?.let { t > it } == true) continue
            var at = track.size
            while (at > 0 && track[at - 1].timestampMs > t) at--
            val before = track.getOrNull(at - 1)
            val after = track.getOrNull(at)
            if (before != null && (t - before.timestampMs < MIN_POINT_INTERVAL_MS ||
                    (before.latitude == p.latitude && before.longitude == p.longitude))) continue
            if (after != null && after.timestampMs - t < MIN_POINT_INTERVAL_MS) continue
            // Thin only once the point is accepted, so spacing is judged against the true neighbours.
            if (track.size >= maxTrackPoints) {
                track = track.filterIndexed { i, _ -> i % 2 == 0 }
                at = track.indexOfLast { it.timestampMs <= t } + 1
            }
            track = ArrayList<TrackPoint>(track.size + 1).apply { addAll(track); add(at, p) }
            kept++
            sink?.invoke(JournalRecord.Point(p))
        }
        if (kept > 0) _recording.update { it.copy(track = track) }
        return kept
    }

    fun addWaypoint(waypoint: Waypoint) {
        sink?.invoke(JournalRecord.Pin(waypoint))
        _recording.update { it.copy(waypoints = it.waypoints + waypoint) }
    }

    /** Bundles the finished hike, or returns null if nothing worth keeping was recorded. */
    fun buildPackage(
        finalSnapshot: ExerciseSnapshot,
        endedAtMs: Long,
        title: String,
        id: String = UUID.randomUUID().toString(),
    ): HikePackage? {
        val r = _recording.value
        if (r.track.isEmpty() && finalSnapshot.distanceM < MIN_PACKAGE_DISTANCE_M) return null
        val startedAt = r.startedAtMs.takeIf { it > 0L } ?: (endedAtMs - finalSnapshot.elapsedMovingMs)
        val summary = HikeSummary(
            id = id,
            title = title,
            startedAtMs = startedAt,
            endedAtMs = endedAtMs,
            distanceM = finalSnapshot.distanceM,
            movingTimeMs = finalSnapshot.elapsedMovingMs,
            elevationGainM = finalSnapshot.elevationGainM,
            elevationLossM = 0.0,
            maxHeartRateBpm = r.peakHeartRateBpm,
            avgHeartRateBpm = r.avgHeartRateBpm,
            steps = finalSnapshot.steps,
            activeCaloriesKcal = finalSnapshot.activeKcal,
            maxPressureDropHpa = r.maxPressureDropHpa,
        )
        return HikePackage(
            summary = summary,
            track = r.track,
            waypoints = r.waypoints,
            telemetrySamples = r.samples,
            gpxXml = GpxWriter.write(title, r.track, r.waypoints),
        )
    }

    /** When full, keep every other item (shape is preserved) and append the newest. */
    private fun <T> appendCapped(list: List<T>, item: T, max: Int): List<T> {
        val base = if (list.size >= max) list.filterIndexed { i, _ -> i % 2 == 0 } else list
        return base + item
    }

    companion object {
        private const val NONE = -1L // "nothing recorded yet" (a subtraction from Long.MIN_VALUE would overflow)
        const val MIN_POINT_INTERVAL_MS = 5_000L
        const val SAMPLE_INTERVAL_MS = 30_000L
        const val MIN_PACKAGE_DISTANCE_M = 10.0

        /** Process-wide instance shared by the service and the UI layer. */
        val shared = HikeRecorder()
    }
}
