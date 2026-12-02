package com.trailhead.wear.sim

import com.trailhead.core.model.TrackPoint
import com.trailhead.core.geo.GeoPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Deterministic fake hike for slice A (emulator demo; replaced by Health Services in slice B).
 *
 * Timeline (simulated minutes): 0-20 climb 60 m, 20-90 flat, 90-110 descend 60 m.
 * Weather: from minute 30 pressure falls an extra 4 hPa/hour, so the storm monitor should
 * fire around minute ~75 once the climb has left its 1-hour window.
 */
class SimulatedHike(
    val startTimeMs: Long,
    private val startLat: Double = 45.6312,
    private val startLon: Double = -122.5310,
) {
    data class Sample(
        val timestampMs: Long,
        val simElapsedMs: Long,
        val latitude: Double,
        val longitude: Double,
        val gpsAltitudeM: Double,
        val baroAltitudeM: Double,
        val pressureHpa: Double,
        val heartRateBpm: Int,
        val distanceM: Double,
        val speedMps: Double,
        val elevationGainM: Double,
        val steps: Long,
        val activeKcal: Double,
    )

    private val loop: List<GeoPoint> = buildLoop()
    private val cumulative: DoubleArray = buildCumulative(loop)
    val loopLengthM: Double = cumulative.last()

    /** The "loaded GPX route": a closed loop starting at the start coordinate. */
    val route: List<TrackPoint> = loop.map { TrackPoint(timestampMs = 0L, latitude = it.lat, longitude = it.lon) }

    fun sampleAt(simElapsedMs: Long): Sample {
        val elapsed = simElapsedMs.coerceAtLeast(0L)
        val tSec = elapsed / 1000.0
        val tMin = elapsed / 60_000.0

        val distance = WALK_SPEED_MPS * tSec
        val (lat, lon) = positionAt(distance % loopLengthM)

        val altitude = altitudeAt(tMin)
        val gpsAltitude = altitude + 2.0 * sin(tMin * 0.9)

        val storm = maxOf(0.0, (tMin - STORM_START_MIN) / 60.0) * STORM_RATE_HPA_PER_HOUR
        val pressure = SEA_LEVEL_HPA - HPA_PER_METER * (altitude - BASE_ALTITUDE_M) - storm +
            0.03 * sin(tMin * 3.1)

        val climbing = tMin < CLIMB_MINUTES
        val hr = 112.0 + 22.0 * (1.0 - exp(-tSec / 900.0)) + 10.0 * sin(tSec / 200.0) +
            (if (climbing) 14.0 else 0.0)

        return Sample(
            timestampMs = startTimeMs + elapsed,
            simElapsedMs = elapsed,
            latitude = lat,
            longitude = lon,
            gpsAltitudeM = gpsAltitude,
            baroAltitudeM = altitude,
            pressureHpa = pressure,
            heartRateBpm = hr.roundToInt(),
            distanceM = distance,
            speedMps = WALK_SPEED_MPS,
            elevationGainM = CLIMB_M * smooth(tMin / CLIMB_MINUTES),
            steps = (distance / STRIDE_M).toLong(),
            activeKcal = tMin * KCAL_PER_MIN,
        )
    }

    private fun altitudeAt(tMin: Double): Double = when {
        tMin < DESCENT_START_MIN -> BASE_ALTITUDE_M + CLIMB_M * smooth(tMin / CLIMB_MINUTES)
        else -> BASE_ALTITUDE_M + CLIMB_M * (1.0 - smooth((tMin - DESCENT_START_MIN) / DESCENT_MINUTES))
    }

    private fun smooth(x: Double): Double {
        val c = x.coerceIn(0.0, 1.0)
        return c * c * (3.0 - 2.0 * c)
    }

    private fun positionAt(s: Double): Pair<Double, Double> {
        val i = cumulative.indexOfLast { it <= s }.coerceIn(0, cumulative.size - 2)
        val span = cumulative[i + 1] - cumulative[i]
        val f = if (span <= 0.0) 0.0 else (s - cumulative[i]) / span
        val a = loop[i]
        val b = loop[i + 1]
        return Pair(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
    }

    private fun metersPerDegLon() = M_PER_DEG_LON_EQUATOR * cos(Math.toRadians(startLat))

    private fun buildLoop(): List<GeoPoint> {
        val n = 160
        val mLon = metersPerDegLon()
        val centerLon = startLon - 550.0 / mLon // so point 0 sits exactly on the start coordinate
        return (0..n).map { i ->
            val a = 2.0 * PI * i / n
            val r = 550.0 + 120.0 * sin(3.0 * a)
            GeoPoint(startLat + r * sin(a) / M_PER_DEG_LAT, centerLon + r * cos(a) / mLon)
        }
    }

    private fun buildCumulative(points: List<GeoPoint>): DoubleArray {
        val mLon = metersPerDegLon()
        val out = DoubleArray(points.size)
        for (i in 1 until points.size) {
            val dx = (points[i].lon - points[i - 1].lon) * mLon
            val dy = (points[i].lat - points[i - 1].lat) * M_PER_DEG_LAT
            out[i] = out[i - 1] + sqrt(dx * dx + dy * dy)
        }
        return out
    }

    companion object {
        const val WALK_SPEED_MPS = 1.25
        private const val M_PER_DEG_LAT = 110_540.0
        private const val M_PER_DEG_LON_EQUATOR = 111_320.0
        private const val BASE_ALTITUDE_M = 85.0
        private const val CLIMB_M = 60.0
        private const val CLIMB_MINUTES = 20.0
        private const val DESCENT_START_MIN = 90.0
        private const val DESCENT_MINUTES = 20.0
        private const val SEA_LEVEL_HPA = 1013.25
        private const val HPA_PER_METER = 0.12
        private const val STORM_START_MIN = 30.0
        private const val STORM_RATE_HPA_PER_HOUR = 4.0
        private const val STRIDE_M = 0.75
        private const val KCAL_PER_MIN = 5.5
    }
}
