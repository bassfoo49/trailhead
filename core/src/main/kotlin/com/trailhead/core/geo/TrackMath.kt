package com.trailhead.core.geo

import com.trailhead.core.model.TrackPoint
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** One sample of an elevation profile: distance along the track, and altitude there. */
data class ProfilePoint(val distanceM: Double, val altitudeM: Double)

object TrackMath {
    private const val EARTH_RADIUS_M = 6_371_008.8

    /** Great-circle distance between two fixes in metres (haversine). */
    fun distanceM(a: TrackPoint, b: TrackPoint): Double =
        distanceM(a.latitude, a.longitude, b.latitude, b.longitude)

    fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val h = sin(dLat / 2).let { it * it } +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).let { it * it }
        return 2.0 * EARTH_RADIUS_M * asin(min(1.0, sqrt(h)))
    }

    /**
     * Total climbing and descending along a series of altitudes. A change only counts once it exceeds
     * [thresholdM] from the last counted level, so sensor noise does not add up to phantom climbing.
     */
    fun elevationChange(altitudes: List<Double>, thresholdM: Double = 3.0): Pair<Double, Double> {
        if (altitudes.size < 2) return 0.0 to 0.0
        var reference = altitudes.first()
        var gain = 0.0
        var loss = 0.0
        for (altitude in altitudes.drop(1)) {
            val change = altitude - reference
            if (change >= thresholdM) {
                gain += change
                reference = altitude
            } else if (change <= -thresholdM) {
                loss += -change
                reference = altitude
            }
        }
        return gain to loss
    }

    /** Distance from the start to each point; the first entry is 0. */
    fun cumulativeDistancesM(track: List<TrackPoint>, sectionStarts: Collection<Int> = emptyList()): DoubleArray {
        val out = DoubleArray(track.size)
        val breaks = sectionStarts.toHashSet()
        // The jump to the start of a new section adds no distance.
        for (i in 1 until track.size) {
            out[i] = out[i - 1] + if (i in breaks) 0.0 else distanceM(track[i - 1], track[i])
        }
        return out
    }

    fun totalDistanceM(track: List<TrackPoint>): Double = cumulativeDistancesM(track).lastOrNull() ?: 0.0

    /**
     * Altitude against distance, lightly smoothed (moving average) and thinned to at most
     * [maxPoints] samples. Empty when fewer than two points have an altitude.
     */
    fun elevationProfile(
        track: List<TrackPoint>,
        maxPoints: Int = 240,
        smoothWindow: Int = 5,
        sectionStarts: Collection<Int> = emptyList(),
    ): List<ProfilePoint> {
        val distances = cumulativeDistancesM(track, sectionStarts)
        val breaks = sectionStarts.toHashSet()
        val sectionOf = IntArray(track.size)
        for (i in 1 until track.size) sectionOf[i] = sectionOf[i - 1] + if (i in breaks) 1 else 0
        val indices = track.indices.filter { track[it].bestAltitudeM?.isFinite() == true }
        val raw = indices.map { ProfilePoint(distances[it], track[it].bestAltitudeM!!) }
        if (raw.size < 2) return emptyList()

        val half = max(0, smoothWindow / 2)
        val smoothed = raw.indices.map { i ->
            val from = max(0, i - half)
            val to = min(raw.lastIndex, i + half)
            // Smoothing never mixes altitudes from two sections.
            val window = (from..to).filter { sectionOf[indices[it]] == sectionOf[indices[i]] }
            ProfilePoint(raw[i].distanceM, window.map { raw[it].altitudeM }.average())
        }
        if (maxPoints < 2 || smoothed.size <= maxPoints) return smoothed

        val step = (smoothed.size - 1).toDouble() / (maxPoints - 1)
        return List(maxPoints) { smoothed[(it * step).roundToInt()] }
    }
}
