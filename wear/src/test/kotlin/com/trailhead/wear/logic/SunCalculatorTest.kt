package com.trailhead.wear.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class SunCalculatorTest {
    private fun ms(iso: String) = Instant.parse(iso).toEpochMilli()

    private fun assertWithinMinutes(expectedIso: String, actualMs: Long?, minutes: Double) {
        assertNotNull(actualMs)
        assertEquals(ms(expectedIso).toDouble(), actualMs!!.toDouble(), minutes * 60_000.0)
    }

    @Test
    fun portlandNovemberSunsetIsAround440PmPst() {
        val sunset = SunCalculator.nextSunsetMs(ms("2026-11-15T20:00:00Z"), 45.5152, -122.6784)
        assertWithinMinutes("2026-11-16T00:40:00Z", sunset, 3.0)
    }

    @Test
    fun portlandJuneSolsticeSunsetIsAround903PmPdt() {
        val sunset = SunCalculator.nextSunsetMs(ms("2026-06-21T20:00:00Z"), 45.5152, -122.6784)
        assertWithinMinutes("2026-06-22T04:03:00Z", sunset, 3.0)
    }

    @Test
    fun sydneySummerSunset() {
        val sunset = SunCalculator.nextSunsetMs(ms("2026-12-21T05:00:00Z"), -33.8688, 151.2093)
        assertWithinMinutes("2026-12-21T09:05:00Z", sunset, 3.0)
    }

    @Test
    fun equatorEquinoxSunsetNearEighteenTen() {
        val sunset = SunCalculator.nextSunsetMs(ms("2026-03-20T12:00:00Z"), 0.0, 0.0)
        assertWithinMinutes("2026-03-20T18:10:00Z", sunset, 3.0)
    }

    @Test
    fun afterSunsetRollsToNextDay() {
        val sunset = SunCalculator.nextSunsetMs(ms("2026-11-16T01:00:00Z"), 45.5152, -122.6784)
        assertWithinMinutes("2026-11-17T00:39:00Z", sunset, 5.0)
    }

    @Test
    fun minutesToSunsetMatchesNextSunset() {
        val now = ms("2026-11-15T20:00:00Z")
        val minutes = SunCalculator.minutesToSunset(now, 45.5152, -122.6784)
        assertNotNull(minutes)
        assertEquals(280.0, minutes!!.toDouble(), 3.0)
    }

    @Test
    fun portlandSunriseIsAround710AmPst() {
        val sunrise = SunCalculator.nextSunriseMs(ms("2026-11-16T02:00:00Z"), 45.5152, -122.6784)
        assertWithinMinutes("2026-11-16T15:09:00Z", sunrise, 4.0)
    }

    @Test
    fun nextEventIsSunsetWhileTheSunIsUp() {
        val event = SunCalculator.nextEvent(ms("2026-11-15T20:00:00Z"), 45.5152, -122.6784)
        assertNotNull(event)
        assertEquals(false, event!!.isSunrise)
        assertWithinMinutes("2026-11-16T00:40:00Z", event.atMs, 3.0)
    }

    @Test
    fun nextEventIsSunriseAtNight() {
        val event = SunCalculator.nextEvent(ms("2026-11-16T02:00:00Z"), 45.5152, -122.6784)
        assertNotNull(event)
        assertEquals(true, event!!.isSunrise)
        assertWithinMinutes("2026-11-16T15:09:00Z", event.atMs, 4.0)
    }

    @Test
    fun nextEventIsNullInPolarDayAndNight() {
        assertNull(SunCalculator.nextEvent(ms("2026-06-21T12:00:00Z"), 78.22, 15.65))
        assertNull(SunCalculator.nextEvent(ms("2026-12-21T12:00:00Z"), 78.22, 15.65))
    }

    @Test
    fun midnightSunHasNoSunset() {
        assertNull(SunCalculator.nextSunsetMs(ms("2026-06-21T12:00:00Z"), 78.22, 15.65))
    }

    @Test
    fun polarNightHasNoSunset() {
        assertNull(SunCalculator.nextSunsetMs(ms("2026-12-21T12:00:00Z"), 78.22, 15.65))
    }
}
