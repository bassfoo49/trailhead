package com.trailhead.core.share

import com.trailhead.core.model.HikeSummary
import java.util.Locale
import kotlin.math.roundToInt

/** Plain-text hike summaries for the system share sheet (messages, social apps, notes). */
object ShareFormat {
    private const val BOOT = "\uD83E\uDD7E" // hiking boot emoji

    fun summaryText(hike: HikeSummary): String {
        val miles = String.format(Locale.US, "%.2f mi", hike.distanceM / 1609.344)
        val gain = String.format(Locale.US, "+%,d ft", (hike.elevationGainM * 3.28084).roundToInt())
        val sb = StringBuilder()
        sb.append(BOOT).append(' ').append(hike.title).append('\n')
        sb.append(miles).append(" in ").append(duration(hike.movingTimeMs)).append(", ").append(gain).append(" gain")
        hike.avgHeartRateBpm?.let { sb.append(", avg ").append(it).append(" bpm") }
        sb.append("\nRecorded with Trailhead")
        return sb.toString()
    }

    fun duration(ms: Long): String {
        val total = ms.coerceAtLeast(0L) / 1000L
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }
}
