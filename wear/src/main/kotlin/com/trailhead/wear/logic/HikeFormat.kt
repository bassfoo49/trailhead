package com.trailhead.wear.logic

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Pure display helpers for the HUD (imperial units, matching the min/mi pace spec). */
object HikeFormat {
    private const val M_PER_MILE = 1609.344
    private const val FT_PER_M = 3.28084
    private const val DEGREE = "\u00B0"
    private const val MAX_PLAUSIBLE_METERS = 20_000.0
    private const val MIN_PACE_DISTANCE_M = 20.0

    fun distanceMiles(meters: Double): String =
        String.format(Locale.US, "%.2f", meters / M_PER_MILE)

    /** "--" for anything that is not a believable altitude (NaN, or a "no data" sentinel like Double.MAX_VALUE). */
    fun feet(meters: Double): String =
        if (!meters.isFinite() || abs(meters) > MAX_PLAUSIBLE_METERS) "--"
        else String.format(Locale.US, "%,d", (meters * FT_PER_M).roundToInt())

    /** Whole-hike average pace in sec/km; null until there is a meaningful distance. */
    fun averagePaceSecPerKm(distanceM: Double, elapsedMs: Long): Double? =
        if (distanceM < MIN_PACE_DISTANCE_M || elapsedMs <= 0L) null
        else (elapsedMs / 1000.0) / (distanceM / 1000.0)

    /** H:MM:SS once past an hour, otherwise M:SS. */
    fun duration(ms: Long): String {
        val totalSec = ms.coerceAtLeast(0L) / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    /** Seconds per km from ground speed; null when effectively stopped. */
    fun paceSecPerKm(speedMps: Double, minSpeedMps: Double = 0.3): Double? =
        if (speedMps.isNaN() || speedMps < minSpeedMps) null else 1000.0 / speedMps

    fun paceMinPerMile(secPerKm: Double?): String {
        if (secPerKm == null || secPerKm.isNaN() || secPerKm <= 0.0) return "--:--"
        val secPerMile = (secPerKm * 1.609344).coerceAtMost(99.0 * 60.0 + 59.0)
        val total = secPerMile.roundToInt()
        return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
    }

    /** "H:MM" countdown, "--:--" when unknown. */
    fun countdown(minutes: Int?): String = when {
        minutes == null -> "--:--"
        minutes <= 0 -> "0:00"
        else -> String.format(Locale.US, "%d:%02d", minutes / 60, minutes % 60)
    }

    fun latitude(lat: Double): String =
        String.format(Locale.US, "%.4f$DEGREE %s", abs(lat), if (lat >= 0) "N" else "S")

    fun longitude(lon: Double): String =
        String.format(Locale.US, "%.4f$DEGREE %s", abs(lon), if (lon >= 0) "E" else "W")

    fun coordinates(lat: Double, lon: Double): String = "${latitude(lat)}, ${longitude(lon)}"

    /** Position of the heart-rate marker on the zone ring: 50% of max HR = 0.0, 100% = 1.0. */
    fun hrRingFraction(bpm: Int, maxHr: Int): Float {
        if (maxHr <= 0 || bpm <= 0) return 0f
        val pct = bpm.toFloat() / maxHr.toFloat()
        return ((pct - 0.5f) / 0.5f).coerceIn(0f, 1f)
    }
}
