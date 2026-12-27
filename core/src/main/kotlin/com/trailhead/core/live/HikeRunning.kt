package com.trailhead.core.live

/** A hike heard from this recently is treated as still running, even if the app restarted since. */
private const val HIKE_MEMORY_MS = 24L * 60 * 60 * 1000

fun hikeLikelyRunning(lastSeenMs: Long, nowMs: Long): Boolean =
    lastSeenMs > 0 && nowMs - lastSeenMs in 0..HIKE_MEMORY_MS
