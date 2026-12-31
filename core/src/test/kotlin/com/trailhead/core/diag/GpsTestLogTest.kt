package com.trailhead.core.diag

import org.junit.Assert.assertEquals
import org.junit.Test

class GpsTestLogTest {
    private val start = GpsLine("start", 0L, 0L)
    private fun fix(sec: Int, north: Double = 0.0, provider: String = "gps") = GpsLine(
        "fix", sec * 1000L, sec * 1_000_000_000L, provider,
        fixNanos = sec * 1_000_000_000L, lat = 47.0 + north / 111_195.0, lon = -121.0, accuracyM = 5f,
    )

    @Test fun damagedAndTornLinesAreSkipped() {
        val good = GpsTestLog.encode(fix(1))
        val text = good + good.replace("47.0", "48.0") + GpsTestLog.encode(fix(2)) + good.take(20)
        assertEquals(listOf(fix(1), fix(2)), GpsTestLog.read(text))
    }

    @Test fun countsDuplicatesOrderAndGapsPerProvider() {
        val s = GpsTestLog.summarize(
            listOf(start, fix(5), fix(30), fix(30), fix(10), fix(5, provider = "play")),
        ).first { it.provider == "gps" }
        assertEquals(3, s.fixes)
        assertEquals(1, s.duplicates)
        assertEquals(1, s.outOfOrder)
        assertEquals(1, s.gapsOver15)
        assertEquals(5.0, s.firstFixSec!!, 0.01)
    }

    @Test fun standingStillAddsNoDistanceButWalkingDoes() {
        val still = (1..100).map { fix(it, north = if (it % 2 == 0) 3.0 else 0.0) }
        assertEquals(0.0, GpsTestLog.summarize(still).single().distanceM, 0.01)
        val walk = (0..100).map { fix(it, north = it * 10.0) }
        assertEquals(1000.0, GpsTestLog.summarize(walk).single().distanceM, 2.0)
    }
}
