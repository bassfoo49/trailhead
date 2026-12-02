package com.trailhead.core.geo

import com.trailhead.core.model.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackMathTest {
    private fun pt(lat: Double, lon: Double, alt: Double? = null, baro: Double? = null) =
        TrackPoint(timestampMs = 0L, latitude = lat, longitude = lon, altitudeGpsM = alt, altitudeBaroM = baro)

    @Test
    fun oneThousandthOfADegreeOfLatitudeIsAbout111Meters() {
        val d = TrackMath.distanceM(pt(45.0, -122.0), pt(45.001, -122.0))
        assertEquals(111.2, d, 0.5)
    }

    @Test
    fun longitudeShrinksWithLatitude() {
        val atEquator = TrackMath.distanceM(pt(0.0, 0.0), pt(0.0, 0.001))
        val at60 = TrackMath.distanceM(pt(60.0, 0.0), pt(60.0, 0.001))
        assertEquals(0.5, at60 / atEquator, 0.01)
    }

    @Test
    fun cumulativeDistancesStartAtZeroAndGrow() {
        val track = listOf(pt(45.0, -122.0), pt(45.001, -122.0), pt(45.002, -122.0))
        val d = TrackMath.cumulativeDistancesM(track)
        assertEquals(0.0, d[0], 0.0)
        assertEquals(222.4, d[2], 1.0)
        assertEquals(d[2], TrackMath.totalDistanceM(track), 0.0001)
    }

    @Test
    fun emptyAndSinglePointTracksHaveZeroDistance() {
        assertEquals(0.0, TrackMath.totalDistanceM(emptyList()), 0.0)
        assertEquals(0.0, TrackMath.totalDistanceM(listOf(pt(1.0, 1.0))), 0.0)
    }

    @Test
    fun elevationChangeIgnoresNoiseBelowTheThreshold() {
        val noisy = List(100) { 100.0 + if (it % 2 == 0) 1.0 else -1.0 }
        val (gain, loss) = TrackMath.elevationChange(noisy, thresholdM = 3.0)
        assertEquals(0.0, gain, 0.0)
        assertEquals(0.0, loss, 0.0)
    }

    @Test
    fun elevationChangeCountsRealClimbingAndDescending() {
        val up = List(101) { it.toDouble() }                // 0 -> 100 m
        val down = List(51) { 100.0 - it }                  // 100 -> 50 m
        val (gain, loss) = TrackMath.elevationChange(up + down, thresholdM = 3.0)
        assertEquals(100.0, gain, 3.0)
        assertEquals(50.0, loss, 3.0)
    }

    @Test
    fun elevationChangeNeedsTwoReadings() {
        assertEquals(0.0 to 0.0, TrackMath.elevationChange(emptyList()))
        assertEquals(0.0 to 0.0, TrackMath.elevationChange(listOf(5.0)))
    }

    @Test
    fun profileIsEmptyWithoutAltitudes() {
        val track = listOf(pt(45.0, -122.0), pt(45.001, -122.0), pt(45.002, -122.0))
        assertTrue(TrackMath.elevationProfile(track).isEmpty())
    }

    @Test
    fun profilePrefersBarometricAltitude() {
        val track = listOf(pt(45.0, -122.0, alt = 100.0, baro = 90.0), pt(45.001, -122.0, alt = 100.0, baro = 90.0))
        val profile = TrackMath.elevationProfile(track, smoothWindow = 1)
        assertEquals(90.0, profile[0].altitudeM, 0.001)
    }

    @Test
    fun smoothingFlattensSpikes() {
        val alts = listOf(100.0, 100.0, 140.0, 100.0, 100.0)
        val track = alts.mapIndexed { i, a -> pt(45.0 + i * 0.001, -122.0, alt = a) }
        val profile = TrackMath.elevationProfile(track, smoothWindow = 5)
        assertTrue(profile.maxOf { it.altitudeM } < 130.0)
    }

    @Test
    fun profileIsThinnedToMaxPointsKeepingBothEnds() {
        val track = (0 until 1000).map { pt(45.0 + it * 0.0001, -122.0, alt = it.toDouble()) }
        val profile = TrackMath.elevationProfile(track, maxPoints = 100, smoothWindow = 1)
        assertEquals(100, profile.size)
        assertEquals(0.0, profile.first().distanceM, 0.001)
        assertEquals(TrackMath.totalDistanceM(track), profile.last().distanceM, 0.001)
    }
}
