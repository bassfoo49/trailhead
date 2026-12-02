package com.trailhead.wear.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HikeFormatTest {
    @Test
    fun durationFormats() {
        assertEquals("1:02:05", HikeFormat.duration(3_725_000L))
        assertEquals("1:05", HikeFormat.duration(65_000L))
        assertEquals("0:00", HikeFormat.duration(-5L))
    }

    @Test
    fun paceConvertsToMinPerMile() {
        val sec = HikeFormat.paceSecPerKm(1.3)
        assertEquals("20:38", HikeFormat.paceMinPerMile(sec))
    }

    @Test
    fun paceIsUnknownWhenStopped() {
        assertNull(HikeFormat.paceSecPerKm(0.1))
        assertEquals("--:--", HikeFormat.paceMinPerMile(null))
    }

    @Test
    fun coordinatesMatchSpecFormat() {
        assertEquals("45.6312\u00B0 N, 122.5310\u00B0 W", HikeFormat.coordinates(45.6312, -122.5310))
        assertEquals("33.8688\u00B0 S", HikeFormat.latitude(-33.8688))
        assertEquals("151.2093\u00B0 E", HikeFormat.longitude(151.2093))
    }

    @Test
    fun distanceAndElevationUnits() {
        assertEquals("1.00", HikeFormat.distanceMiles(1609.344))
        assertEquals("3,281", HikeFormat.feet(1000.0))
    }

    @Test
    fun implausibleAltitudesShowAsDashes() {
        assertEquals("--", HikeFormat.feet(Double.MAX_VALUE))
        assertEquals("--", HikeFormat.feet(Double.NaN))
        assertEquals("--", HikeFormat.feet(Double.POSITIVE_INFINITY))
        assertEquals("0", HikeFormat.feet(0.0))
    }

    @Test
    fun averagePaceUsesWholeHike() {
        // One mile in ten minutes -> 10:00 min/mi.
        val sec = HikeFormat.averagePaceSecPerKm(1609.344, 600_000L)
        assertEquals("10:00", HikeFormat.paceMinPerMile(sec))
        assertNull(HikeFormat.averagePaceSecPerKm(5.0, 600_000L))
        assertNull(HikeFormat.averagePaceSecPerKm(1000.0, 0L))
    }

    @Test
    fun countdownFormats() {
        assertEquals("2:14", HikeFormat.countdown(134))
        assertEquals("0:00", HikeFormat.countdown(0))
        assertEquals("--:--", HikeFormat.countdown(null))
    }

    @Test
    fun ringFractionSpansFiftyToHundredPercent() {
        assertEquals(0f, HikeFormat.hrRingFraction(92, 184), 0.001f)
        assertEquals(0.5f, HikeFormat.hrRingFraction(138, 184), 0.001f)
        assertEquals(1f, HikeFormat.hrRingFraction(184, 184), 0.001f)
        assertEquals(1f, HikeFormat.hrRingFraction(200, 184), 0.001f)
        assertEquals(0f, HikeFormat.hrRingFraction(60, 0), 0.001f)
    }
}
