package com.trailhead.wear.logic

import com.trailhead.core.model.StormAlertLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StormDropDetectorTest {

    /** Feeds one sample per minute; [fn] maps minute index -> (pressure hPa, GPS altitude m). */
    private fun feed(
        minutes: Int,
        detector: StormDropDetector = StormDropDetector(),
        fn: (Int) -> Pair<Double, Double?>,
    ): List<StormDropDetector.Assessment> =
        (0 until minutes).map { i ->
            val (p, alt) = fn(i)
            detector.update(i * 60_000L, p, alt)
        }

    @Test
    fun fastDropWhileStationaryRaisesWarning() {
        val res = feed(66) { i -> 1015.0 - i * 0.05 to 100.0 } // 3 hPa/hour, flat
        assertEquals(StormAlertLevel.WARNING, res.last().level)
        assertEquals(-3.25, res.last().deltaHpa!!, 0.01)
    }

    @Test
    fun moderateDropRaisesWatchOnly() {
        val res = feed(66) { i -> 1015.0 - i * (2.0 / 60.0) to 100.0 } // 2 hPa/hour
        assertEquals(StormAlertLevel.WATCH, res.last().level)
    }

    @Test
    fun dropWhileDescendingStillAlerts() {
        val res = feed(66) { i -> 1015.0 - i * 0.05 to 150.0 - i * (50.0 / 60.0) }
        assertEquals(StormAlertLevel.WARNING, res.last().level)
    }

    @Test
    fun pressureFallFromClimbingNeverAlerts() {
        // +100 m over an hour makes pressure fall ~12 hPa purely from altitude.
        val res = feed(66) { i -> 1015.0 - i * 0.2 to 100.0 + i * (100.0 / 60.0) }
        assertTrue(res.all { it.level == StormAlertLevel.NONE })
        assertTrue(res.last().deltaHpa!! < -10.0) // delta is still reported for display
    }

    @Test
    fun steadyPressureWithSensorNoiseStaysQuiet() {
        val res = feed(200) { i -> 1013.0 + (if (i % 2 == 0) -0.05 else 0.05) to 100.0 }
        assertTrue(res.all { it.level == StormAlertLevel.NONE })
    }

    @Test
    fun tooLittleDataNeverAlerts() {
        val res = feed(11) { i -> 1015.0 - i * 0.5 to 100.0 } // big drop, only 10 minutes of data
        assertEquals(StormAlertLevel.NONE, res.last().level)
        assertNull(res.last().deltaHpa)
    }

    @Test
    fun missingAltitudeCannotRaiseAlertButStillReportsDelta() {
        val res = feed(66) { i -> 1015.0 - i * 0.05 to null }
        assertEquals(StormAlertLevel.NONE, res.last().level)
        assertNotNull(res.last().deltaHpa)
    }

    @Test
    fun escalationIsAnnouncedOncePerLevel() {
        val res = feed(121) { i -> 1015.0 - i * 0.05 to 100.0 }
        val events = res.filter { it.newlyEscalated }.map { it.level }
        assertEquals(listOf(StormAlertLevel.WATCH, StormAlertLevel.WARNING), events)
        assertEquals(StormAlertLevel.WARNING, res.last().level)
    }

    @Test
    fun resetClearsState() {
        val detector = StormDropDetector()
        feed(66, detector) { i -> 1015.0 - i * 0.05 to 100.0 }
        detector.reset()
        val after = detector.update(0L, 1000.0, 100.0)
        assertEquals(StormAlertLevel.NONE, after.level)
        assertNull(after.deltaHpa)
    }

    @Test
    fun invalidSamplesAreIgnored() {
        val detector = StormDropDetector()
        val r = detector.update(0L, Double.NaN, 100.0)
        assertEquals(StormAlertLevel.NONE, r.level)
        assertNull(r.deltaHpa)
    }
}
