package com.trailhead.app.sync

import android.content.Context
import com.trailhead.core.live.hikeLikelyRunning

/** Remembers on disk that the watch has a hike running, because the live view is only in memory. */
object HikeMarker {
    private const val PREFS = "hike-marker"
    private const val KEY = "lastSeenMs"
    private const val REWRITE_MS = 10L * 60 * 1000

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Telemetry arrives every few seconds, so the file is only rewritten now and then. */
    fun seen(context: Context) {
        val now = System.currentTimeMillis()
        if (now - prefs(context).getLong(KEY, 0L) > REWRITE_MS) prefs(context).edit().putLong(KEY, now).apply()
    }

    fun ended(context: Context) {
        if (prefs(context).contains(KEY)) prefs(context).edit().remove(KEY).apply()
    }

    fun running(context: Context) = hikeLikelyRunning(prefs(context).getLong(KEY, 0L), System.currentTimeMillis())
}
