package com.trailhead.wear.service

import com.trailhead.core.model.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Test

class HikeRecorderBatchTest {
    private fun at(second: Int) = TrackPoint(second * 1000L, 47.0 + second * 1e-5, -121.0)
    private fun HikeRecorder.seconds() = recording.value.track.map { (it.timestampMs / 1000).toInt() }

    @Test fun keepsAWholeBatchByItsOwnTimes() {
        val rec = HikeRecorder()
        rec.addPoints((0..20).map(::at).shuffled())
        assertEquals(listOf(0, 5, 10, 15, 20), rec.seconds())
    }

    @Test fun ignoresDuplicatesAndInsertsLateSamplesInOrder() {
        val rec = HikeRecorder()
        rec.addPoints(listOf(at(0), at(20)))
        assertEquals(0, rec.addPoints(listOf(at(0), at(20))))
        rec.addPoints(listOf(at(10), at(18)))
        assertEquals(listOf(0, 10, 20), rec.seconds())
    }

    @Test fun skipsPausedSamplesEvenWhenDeliveredLate() {
        val rec = HikeRecorder()
        rec.setPaused(true, 7_000L)
        rec.setPaused(false, 23_000L)
        rec.addPoints((0..30).map(::at))
        assertEquals(listOf(0, 5, 23, 28), rec.seconds())
    }
}
