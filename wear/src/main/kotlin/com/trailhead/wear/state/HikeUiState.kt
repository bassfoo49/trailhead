package com.trailhead.wear.state

import com.trailhead.core.model.TrackPoint
import com.trailhead.core.model.WatchTelemetry
import com.trailhead.core.model.Waypoint
import com.trailhead.wear.logic.StormDropDetector

/** Everything the watch UI renders. Slice B/C will feed the same shape from real sensors. */
data class HikeUiState(
    val telemetry: WatchTelemetry,
    /** The loaded GPX route (dashed orange on the breadcrumb). */
    val route: List<TrackPoint>,
    /** The walked track (solid green). */
    val track: List<TrackPoint>,
    val waypoints: List<Waypoint>,
    val storm: StormDropDetector.Assessment?,
    val maxHr: Int,
    val gpsAccuracyM: Float?,
    /** Whole-hike heart rate stats for the summary screen; null if no heart rate was recorded. */
    val avgHeartRateBpm: Int? = null,
    val peakHeartRateBpm: Int? = null,
    /** Whether the paired phone is receiving telemetry; null when there is no sync (simulator). */
    val phoneLinked: Boolean? = null,
    /** True once the finished hike has been queued for delivery to the phone. */
    val packageQueued: Boolean = false,
    /** Null shows "Progress unavailable". */
    val estimatedProgressPercent: Int? = null,
)
