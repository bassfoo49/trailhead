package com.trailhead.wear.service

import com.trailhead.core.model.ExerciseState
import com.trailhead.core.model.StormAlertLevel
import com.trailhead.core.model.Waypoint
import com.trailhead.wear.logic.StormDropDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HikeRecorderTest {
    private fun snap(i: Int, state: ExerciseState = ExerciseState.ACTIVE, hr: Int? = 100 + i, moving: Boolean = true) =
        ExerciseSnapshot(
            state = state,
            heartRateBpm = hr,
            latitude = 45.0 + if (moving) i * 0.0001 else 0.0,
            longitude = -122.0,
            gpsAltitudeM = 100.0,
            distanceM = i * 6.0,
            elapsedMovingMs = i * 1_000L,
            steps = i * 8L,
        )

    /** Feeds one snapshot per second starting at t0. */
    private fun HikeRecorder.feed(seconds: Int, t0: Long = 1_000_000L, make: (Int) -> ExerciseSnapshot = { snap(it) }) {
        for (i in 0 until seconds) {
            val s = make(i)
            record(s, TelemetryMapper.fromSnapshot(s, t0 + i * 1_000L))
        }
    }

    @Test
    fun pointsAreSpacedAtLeastFiveSeconds() {
        val rec = HikeRecorder()
        rec.feed(21)
        val track = rec.recording.value.track
        assertEquals(5, track.size) // t = 0, 5, 10, 15, 20 s
        track.zipWithNext().forEach { (a, b) -> assertTrue(b.timestampMs - a.timestampMs >= 5_000L) }
    }

    @Test
    fun pausedAndIdleSnapshotsAreNotRecorded() {
        val rec = HikeRecorder()
        rec.feed(30) { snap(it, state = ExerciseState.PAUSED) }
        rec.feed(30) { snap(it, state = ExerciseState.IDLE) }
        assertTrue(rec.recording.value.track.isEmpty())
        assertEquals(0, rec.recording.value.hrCount)
    }

    @Test
    fun stationaryFixIsNotDuplicated() {
        val rec = HikeRecorder()
        rec.feed(40) { snap(it, moving = false) }
        assertEquals(1, rec.recording.value.track.size)
    }

    @Test
    fun trackIsDecimatedAtTheCapAndKeepsTheLatestPoint() {
        val rec = HikeRecorder(maxTrackPoints = 10)
        rec.feed(300)
        val track = rec.recording.value.track
        assertTrue(track.size <= 10)
        // The newest recorded fix (t = 295 s) must survive decimation.
        assertEquals(1_000_000L + 295_000L, track.last().timestampMs)
    }

    @Test
    fun telemetrySamplesAreThirtySecondsApart() {
        val rec = HikeRecorder()
        rec.feed(95)
        assertEquals(4, rec.recording.value.samples.size) // 0, 30, 60, 90 s
    }

    @Test
    fun heartRateStatsAreTracked() {
        val rec = HikeRecorder()
        rec.feed(10) { snap(it, hr = 100 + it * 10) } // 100..190
        val r = rec.recording.value
        assertEquals(190, r.peakHeartRateBpm)
        assertEquals(145, r.avgHeartRateBpm)
    }

    @Test
    fun largestPressureFallIsKeptAsAPositiveNumber() {
        val rec = HikeRecorder()
        val falls = listOf(-1.0, -3.2, -2.0)
        rec.feed(3) { i ->
            snap(i).copy(storm = StormDropDetector.Assessment(StormAlertLevel.WARNING, falls[i], 60, 0.0, false))
        }
        assertEquals(3.2f, rec.recording.value.maxPressureDropHpa!!, 0.001f)
    }

    @Test
    fun waypointsAreStored() {
        val rec = HikeRecorder()
        rec.addWaypoint(Waypoint(id = "a", timestampMs = 1L, latitude = 1.0, longitude = 2.0))
        rec.addWaypoint(Waypoint(id = "b", timestampMs = 2L, latitude = 1.0, longitude = 2.0))
        assertEquals(listOf("a", "b"), rec.recording.value.waypoints.map { it.id })
    }

    @Test
    fun packageIsNullWhenNothingWasRecorded() {
        val rec = HikeRecorder()
        assertNull(rec.buildPackage(ExerciseSnapshot(), endedAtMs = 5_000L, title = "Empty"))
    }

    @Test
    fun packageCarriesSummaryTrackPinsAndGpx() {
        val rec = HikeRecorder()
        rec.reset(startedAtMs = 1_000_000L)
        rec.feed(60)
        rec.addWaypoint(Waypoint(id = "p1", timestampMs = 1_030_000L, latitude = 45.0, longitude = -122.0, label = "Pin 1"))

        val last = snap(59)
        val pkg = rec.buildPackage(last, endedAtMs = 1_060_000L, title = "Test hike", id = "hike-1")
        assertNotNull(pkg)
        pkg!!
        assertEquals("hike-1", pkg.summary.id)
        assertEquals("Test hike", pkg.summary.title)
        assertEquals(1_000_000L, pkg.summary.startedAtMs)
        assertEquals(last.distanceM, pkg.summary.distanceM, 0.001)
        assertEquals(59_000L, pkg.summary.movingTimeMs)
        assertEquals(last.steps, pkg.summary.steps)
        assertEquals(12, pkg.track.size) // one fix every 5 s over 60 s
        assertEquals(1, pkg.waypoints.size)
        assertTrue(pkg.gpxXml!!.contains("<trkpt"))
        assertTrue(pkg.gpxXml!!.contains("Pin 1"))
    }

    @Test
    fun resetClearsEverything() {
        val rec = HikeRecorder()
        rec.feed(30)
        rec.addWaypoint(Waypoint(id = "a", timestampMs = 1L, latitude = 1.0, longitude = 2.0))
        rec.reset()
        val r = rec.recording.value
        assertTrue(r.track.isEmpty() && r.waypoints.isEmpty() && r.samples.isEmpty())
        assertEquals(0, r.hrCount)
    }
}
