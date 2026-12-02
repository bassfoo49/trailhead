package com.trailhead.wear.logic

import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

/**
 * Offline sunrise/sunset times using the NOAA solar-position equations (no network, no tables).
 * Accuracy is about +/- 1-2 minutes at mid latitudes. Longitude is positive EAST.
 */
object SunCalculator {
    /** 90 deg + 50 arcmin: standard atmospheric refraction plus the solar radius. */
    private const val SUNSET_ZENITH_DEG = 90.833
    private const val MS_PER_DAY = 86_400_000L

    /** The next sun event: [isSunrise] true means the sun is currently down. */
    data class SunEvent(val isSunrise: Boolean, val atMs: Long)

    /** Epoch millis of the first sunset strictly after [nowMs], or null in polar day/night. */
    fun nextSunsetMs(nowMs: Long, latitudeDeg: Double, longitudeDeg: Double): Long? =
        nextEventMs(nowMs, latitudeDeg, longitudeDeg, rise = false)

    /** Epoch millis of the first sunrise strictly after [nowMs], or null in polar day/night. */
    fun nextSunriseMs(nowMs: Long, latitudeDeg: Double, longitudeDeg: Double): Long? =
        nextEventMs(nowMs, latitudeDeg, longitudeDeg, rise = true)

    /** Whole minutes until the next sunset (rounded down), or null if there is none. */
    fun minutesToSunset(nowMs: Long, latitudeDeg: Double, longitudeDeg: Double): Int? =
        nextSunsetMs(nowMs, latitudeDeg, longitudeDeg)?.let { ((it - nowMs) / 60_000L).toInt() }

    /** Whichever of sunrise/sunset comes first: sunset while the sun is up, sunrise at night. */
    fun nextEvent(nowMs: Long, latitudeDeg: Double, longitudeDeg: Double): SunEvent? {
        val rise = nextSunriseMs(nowMs, latitudeDeg, longitudeDeg)
        val set = nextSunsetMs(nowMs, latitudeDeg, longitudeDeg)
        if (rise == null && set == null) return null
        if (set == null) return SunEvent(true, rise!!)
        if (rise == null) return SunEvent(false, set)
        return if (rise < set) SunEvent(true, rise) else SunEvent(false, set)
    }

    private fun nextEventMs(nowMs: Long, lat: Double, lon: Double, rise: Boolean): Long? {
        val baseDay = Math.floorDiv(nowMs, MS_PER_DAY)
        var best: Long? = null
        for (offset in -1L..1L) {
            val day = baseDay + offset
            val minutes = eventUtcMinutes(day, lat, lon, rise) ?: continue
            val t = day * MS_PER_DAY + (minutes * 60_000.0).roundToLong()
            if (t > nowMs && (best == null || t < best)) best = t
        }
        return best
    }

    /** Minutes after 00:00 UTC of [epochDay] at which that solar day's event occurs (may be <0 or >1440). */
    private fun eventUtcMinutes(epochDay: Long, lat: Double, lon: Double, rise: Boolean): Double? {
        val jd0 = epochDay + 2440587.5
        val first = solveEvent(jd0 + 0.5 - lon / 360.0, lat, lon, rise) ?: return null
        return solveEvent(jd0 + first / 1440.0, lat, lon, rise)
    }

    private fun solveEvent(julianDay: Double, lat: Double, lon: Double, rise: Boolean): Double? {
        val t = (julianDay - 2451545.0) / 36525.0
        val eqTime = equationOfTimeMinutes(t)
        val decl = declinationRad(t)
        val latRad = Math.toRadians(lat)
        val cosHa = cos(Math.toRadians(SUNSET_ZENITH_DEG)) / (cos(latRad) * cos(decl)) -
            tan(latRad) * tan(decl)
        if (cosHa.isNaN() || cosHa > 1.0 || cosHa < -1.0) return null // sun never sets / never rises
        val haDeg = Math.toDegrees(acos(cosHa))
        // Sunrise is before solar noon (+HA west of the noon meridian), sunset after (-HA).
        val signedHa = if (rise) haDeg else -haDeg
        return 720.0 - 4.0 * (lon + signedHa) - eqTime
    }

    private fun meanLongitudeDeg(t: Double) =
        (280.46646 + t * (36000.76983 + t * 0.0003032)).mod(360.0)

    private fun meanAnomalyDeg(t: Double) = 357.52911 + t * (35999.05029 - 0.0001537 * t)

    private fun eccentricity(t: Double) = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)

    private fun obliquityRad(t: Double): Double {
        val seconds = 21.448 - t * (46.8150 + t * (0.00059 - t * 0.001813))
        val mean = 23.0 + (26.0 + seconds / 60.0) / 60.0
        val omega = 125.04 - 1934.136 * t
        return Math.toRadians(mean + 0.00256 * cos(Math.toRadians(omega)))
    }

    private fun equationOfTimeMinutes(t: Double): Double {
        val l0 = Math.toRadians(meanLongitudeDeg(t))
        val m = Math.toRadians(meanAnomalyDeg(t))
        val e = eccentricity(t)
        val y = tan(obliquityRad(t) / 2.0).pow(2)
        val eq = y * sin(2.0 * l0) -
            2.0 * e * sin(m) +
            4.0 * e * y * sin(m) * cos(2.0 * l0) -
            0.5 * y * y * sin(4.0 * l0) -
            1.25 * e * e * sin(2.0 * m)
        return Math.toDegrees(eq) * 4.0
    }

    private fun declinationRad(t: Double): Double {
        val m = Math.toRadians(meanAnomalyDeg(t))
        val center = sin(m) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
            sin(2.0 * m) * (0.019993 - 0.000101 * t) +
            sin(3.0 * m) * 0.000289
        val trueLong = meanLongitudeDeg(t) + center
        val omega = 125.04 - 1934.136 * t
        val apparent = trueLong - 0.00569 - 0.00478 * sin(Math.toRadians(omega))
        return asin(sin(obliquityRad(t)) * sin(Math.toRadians(apparent)))
    }
}
