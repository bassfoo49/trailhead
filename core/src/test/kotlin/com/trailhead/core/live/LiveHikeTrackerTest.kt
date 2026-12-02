package com.trailhead.core.live

import com.trailhead.core.model.ExerciseState
import com.trailhead.core.model.WatchTelemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveHikeTrackerTest {
    /** A telemetry packet; each step of i moves about 11 m north and 15 m along the hike. */
    private fun packet(
        i: Int,
        state: ExerciseState = ExerciseState.ACTIVE,
        alt: Double? = 100.0 + i,
        elapsedMs: Long = i * 3_000L,
        withFix: Boolean = true,
    ) = WatchTelemetry(
        timestampMs = 1_000_000L + i * 3_000L,
        exerciseState = state,
        distanceM = i * 15.0,
        elapsedMovingMs = elapsedMs,
        baroAltitudeM = alt,
        latitude = if (withFix) 45.0 + i * 0.0001 else null,
        longitude = if (withFix) -122.0 else null,
    )

    @Test
    fun startsWithNoHike() {
        assertEquals(HikePhase.NONE, LiveHikeTracker().snapshot.phase)
    }

    @Test
    fun activeTelemetryBuildsTrackAndProfile() {
        val tracker = LiveHikeTracker()
        for (i in 0 until 10) tracker.onTelemetry(packet(i))
        val s = tracker.snapshot
        assertEquals(HikePhase.ACTIVE, s.phase)
        assertEquals(10, s.track.size)
        assertEquals(10, s.profile.size)
        assertEquals(135.0, s.profile.last().distanceM, 0.001)
    }

    @Test
    fun pausedTelemetryKeepsPhaseButAddsNothing() {
        val tracker = LiveHikeTracker()
        for (i in 0 until 5) tracker.onTelemetry(packet(i))
        for (i in 5 until 15) tracker.onTelemetry(packet(i, state = ExerciseState.PAUSED))
        assertEquals(HikePhase.ACTIVE, tracker.snapshot.phase)
        assertEquals(5, tracker.snapshot.track.size)
    }

    @Test
    fun endedKeepsTheDataUntilCleared() {
        val tracker = LiveHikeTracker()
        for (i in 0 until 5) tracker.onTelemetry(packet(i))
        tracker.onTelemetry(packet(5, state = ExerciseState.ENDED))
        assertEquals(HikePhase.ENDED, tracker.snapshot.phase)
        assertEquals(5, tracker.snapshot.track.size)
        tracker.clearEnded()
        assertEquals(HikePhase.NONE, tracker.snapshot.phase)
        assertTrue(tracker.snapshot.track.isEmpty())
    }

    @Test
    fun markEndedFinishesAnActiveHikeAndKeepsItsData() {
        val tracker = LiveHikeTracker()
        for (i in 0 until 5) tracker.onTelemetry(packet(i))
        tracker.markEnded()
        assertEquals(HikePhase.ENDED, tracker.snapshot.phase)
        assertEquals(ExerciseState.ENDED, tracker.snapshot.telemetry?.exerciseState)
        assertEquals(5, tracker.snapshot.track.size)
    }

    @Test
    fun markEndedDoesNothingWithoutAnActiveHike() {
        val tracker = LiveHikeTracker()
        tracker.markEnded()
        assertEquals(HikePhase.NONE, tracker.snapshot.phase)
    }

    @Test
    fun aNewHikeAfterAnEndedOneStartsFresh() {
        val tracker = LiveHikeTracker()
        for (i in 0 until 5) tracker.onTelemetry(packet(i))
        tracker.onTelemetry(packet(5, state = ExerciseState.ENDED))
        tracker.onTelemetry(packet(0, state = ExerciseState.PREPARING, elapsedMs = 0L))
        tracker.onTelemetry(packet(1))
        assertEquals(HikePhase.ACTIVE, tracker.snapshot.phase)
        assertEquals(1, tracker.snapshot.track.size)
    }

    @Test
    fun theHikeClockJumpingBackwardsAlsoStartsFresh() {
        val tracker = LiveHikeTracker()
        for (i in 0 until 40) tracker.onTelemetry(packet(i)) // 117 s elapsed
        tracker.onTelemetry(packet(40, elapsedMs = 2_000L))   // watch restarted a hike
        assertEquals(1, tracker.snapshot.track.size)
    }

    @Test
    fun trackPointsCloserThanThreeMetersAreSkipped() {
        val tracker = LiveHikeTracker()
        repeat(10) { tracker.onTelemetry(packet(0).copy(timestampMs = 1_000_000L + it * 3_000L)) } // never moves
        assertEquals(1, tracker.snapshot.track.size)
    }

    @Test
    fun profilePointsAreSpacedByDistance() {
        val tracker = LiveHikeTracker(minProfileSpacingM = 40.0)
        for (i in 0 until 20) tracker.onTelemetry(packet(i)) // 15 m per packet
        val distances = tracker.snapshot.profile.map { it.distanceM }
        assertTrue(distances.zipWithNext().all { (a, b) -> b - a >= 40.0 })
    }

    @Test
    fun missingFixOrAltitudeAddsNoPoints() {
        val tracker = LiveHikeTracker()
        for (i in 0 until 5) tracker.onTelemetry(packet(i, alt = null, withFix = false))
        assertTrue(tracker.snapshot.track.isEmpty())
        assertTrue(tracker.snapshot.profile.isEmpty())
        assertEquals(HikePhase.ACTIVE, tracker.snapshot.phase)
    }

    @Test
    fun listsAreCappedAndKeepTheNewestPoint() {
        val tracker = LiveHikeTracker(maxTrackPoints = 10, maxProfilePoints = 10)
        for (i in 0 until 200) tracker.onTelemetry(packet(i))
        val s = tracker.snapshot
        assertTrue(s.track.size <= 10 && s.profile.size <= 10)
        assertEquals(1_000_000L + 199 * 3_000L, s.track.last().timestampMs)
        assertEquals(199 * 15.0, s.profile.last().distanceM, 0.001)
    }
}
