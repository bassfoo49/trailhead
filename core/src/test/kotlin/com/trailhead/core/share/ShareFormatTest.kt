package com.trailhead.core.share

import com.trailhead.core.model.HikeSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareFormatTest {
    private val hike = HikeSummary(
        id = "h1", title = "Hike Nov 16, 2026 3:42 PM", startedAtMs = 0L, endedAtMs = 0L,
        distanceM = 8_368.0, movingTimeMs = 6_130_000L, elevationGainM = 378.0, elevationLossM = 0.0,
        avgHeartRateBpm = 128,
    )

    @Test
    fun summaryContainsTheKeyNumbers() {
        val text = ShareFormat.summaryText(hike)
        assertTrue(text.contains("Hike Nov 16, 2026 3:42 PM"))
        assertTrue(text.contains("5.20 mi"))
        assertTrue(text.contains("1:42:10"))
        assertTrue(text.contains("+1,240 ft"))
        assertTrue(text.contains("avg 128 bpm"))
        assertTrue(text.endsWith("Recorded with Trailhead"))
    }

    @Test
    fun heartRateIsOmittedWhenUnknown() {
        assertFalse(ShareFormat.summaryText(hike.copy(avgHeartRateBpm = null)).contains("bpm"))
    }

    @Test
    fun durationFormats() {
        assertEquals("1:05", ShareFormat.duration(65_000L))
        assertEquals("1:02:05", ShareFormat.duration(3_725_000L))
        assertEquals("0:00", ShareFormat.duration(-1L))
    }
}
