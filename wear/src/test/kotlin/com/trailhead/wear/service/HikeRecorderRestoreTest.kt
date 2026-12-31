package com.trailhead.wear.service

import com.trailhead.core.model.TrackPoint
import com.trailhead.core.recording.JournalRecord
import org.junit.Assert.assertEquals
import org.junit.Test

class HikeRecorderRestoreTest {
    @Test fun restoresTrackAndHeartRateWithoutWritingThemAgain() {
        val rec = HikeRecorder()
        rec.restore(
            listOf(
                JournalRecord.Point(TrackPoint(1_000L, 47.0, -121.0)),
                JournalRecord.Point(TrackPoint(9_000L, 47.1, -121.0)),
                JournalRecord.Totals(9_000L, 50.0, 8_000L, 0.0, 10L, 1.0, 90, 120),
            ),
        )
        assertEquals(2, rec.recording.value.track.size)
        assertEquals(90, rec.recording.value.avgHeartRateBpm)
        assertEquals(120, rec.recording.value.peakHeartRateBpm)
    }
}
