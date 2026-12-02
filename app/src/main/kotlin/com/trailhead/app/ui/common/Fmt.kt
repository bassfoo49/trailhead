package com.trailhead.app.ui.common

import com.trailhead.core.share.ShareFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Display formatting for the phone UI (imperial, matching the watch). */
object Fmt {
    fun miles(meters: Double): String = String.format(Locale.US, "%.2f mi", meters / 1609.344)

    fun feet(meters: Double): String = String.format(Locale.US, "%,d ft", (meters * 3.28084).roundToInt())

    fun duration(ms: Long): String = ShareFormat.duration(ms)

    /** Pace as min/mi from a whole-hike average, or "--" if it cannot be computed. */
    fun pace(distanceM: Double, movingMs: Long): String {
        if (distanceM < 20.0 || movingMs <= 0L) return "--"
        val secPerMile = (movingMs / 1000.0) / (distanceM / 1609.344)
        val total = secPerMile.coerceAtMost(99.0 * 60.0 + 59.0).roundToInt()
        return String.format(Locale.US, "%d:%02d /mi", total / 60, total % 60)
    }

    /** Current pace from the watch's seconds-per-km figure, as min/mi; "--" when standing still. */
    fun paceFromSecPerKm(secPerKm: Double?): String {
        if (secPerKm == null || secPerKm.isNaN() || secPerKm <= 0.0) return "--"
        val total = (secPerKm * 1.609344).coerceAtMost(99.0 * 60.0 + 59.0).roundToInt()
        return String.format(Locale.US, "%d:%02d /mi", total / 60, total % 60)
    }

    /** "2h 14m", "45m" or "--". */
    fun countdown(minutes: Int?): String = when {
        minutes == null -> "--"
        minutes <= 0 -> "now"
        minutes >= 60 -> String.format(Locale.US, "%dh %02dm", minutes / 60, minutes % 60)
        else -> "${minutes}m"
    }

    fun time(epochMs: Long): String =
        DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
            .format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))

    fun dateTime(epochMs: Long): String =
        DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a", Locale.getDefault())
            .format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))

    fun coordinates(lat: Double, lon: Double): String =
        String.format(Locale.US, "%.5f, %.5f", lat, lon)
}
