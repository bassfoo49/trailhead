package com.trailhead.core.recording

import com.trailhead.core.model.GapReason
import com.trailhead.core.model.TrackPoint
import com.trailhead.core.sync.TrailCodec
import com.trailhead.core.recording.JournalRecord as R
import org.junit.Assert.*
import org.junit.Test

class JournalTest {
    private val header = R.Header("h1", 0L)
    private fun point(s: Int) = R.Point(TrackPoint(s * 1000L, 47.0 + s * 1e-6, -121.0))
    private val end = R.End(100_000L, "Hike")
    private fun bytes(vararg records: R) = records.fold(ByteArray(0)) { all, r -> all + Journal.line(r) }
    private fun built(bytes: ByteArray) =
        (JournalReplay.build(Journal.read(bytes), "Partial") as JournalReplay.Result.Built).pkg

    @Test fun finishedHikeIsComplete() {
        val pkg = built(bytes(header, point(1), point(6), end))
        assertEquals(2, pkg.track.size)
        assertFalse(pkg.summary.incomplete)
    }

    @Test fun tornLastLineIsDroppedAndTheHikeIsIncomplete() {
        val whole = bytes(header, point(1))
        val torn = whole + Journal.line(point(6)).copyOf(20)
        assertEquals(whole.size, Journal.read(torn).wholeBytes)
        assertEquals(1, built(torn).track.size)
        assertTrue(built(torn).summary.incomplete)
    }

    @Test fun damagedLineIsCountedAndLaterLinesStillRead() {
        val bad = Journal.line(point(6)).also { it[20] = '#'.code.toByte() }
        val pkg = built(bytes(header, point(1)) + bad + bytes(point(11), end))
        assertEquals(2, pkg.track.size)
        assertEquals(1, pkg.damagedRecords)
        assertTrue(pkg.summary.incomplete)
    }

    @Test fun missingHeaderOrNewerVersionIsKeptNotBuilt() {
        for (data in listOf(bytes(point(1)), bytes(header.copy(version = 2), point(1)))) {
            assertEquals(JournalReplay.Result.Unreadable, JournalReplay.build(Journal.read(data), "x"))
        }
    }

    @Test fun pauseAndInterruptionBecomeGaps() {
        val pkg = built(bytes(header, point(1), R.Pause(true, 2_000L), R.Pause(false, 20_000L),
            point(21), R.Rejoined(60_000L), point(61)))
        assertEquals(listOf(GapReason.PAUSED, GapReason.INTERRUPTED), pkg.gaps.map { it.reason })
        assertEquals(21_000L, pkg.gaps[1].startMs)
    }

    @Test fun keepsAll36000PointsThroughEncoding() {
        val records = listOf<R>(header) + (1..36_000).map(::point) + end
        val data = java.io.ByteArrayOutputStream().also { out -> records.forEach { out.write(Journal.line(it)) } }
        val pkg = built(data.toByteArray())
        assertEquals(36_000, TrailCodec.decodePackage(TrailCodec.encode(pkg)).track.size)
    }

    @Test fun packageFromBeforeTheNewFieldsStillDecodes() {
        val old = """{"summary":{"id":"a","title":"t","startedAtMs":0,"endedAtMs":1,"distanceM":1.0,
            "movingTimeMs":1,"elevationGainM":0.0,"elevationLossM":0.0},"track":[]}"""
        val pkg = TrailCodec.decodePackage(old.toByteArray())
        assertFalse(pkg.summary.incomplete)
        assertTrue(pkg.gaps.isEmpty())
    }
}
