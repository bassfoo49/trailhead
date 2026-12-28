package com.trailhead.core.model

import kotlinx.serialization.Serializable

/** Aggregate numbers stored in the logbook list (cheap to load without the full track). */
@Serializable
data class HikeSummary(
    val id: String,
    val title: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val distanceM: Double,
    val movingTimeMs: Long,
    val elevationGainM: Double,
    val elevationLossM: Double,
    val maxHeartRateBpm: Int? = null,
    val avgHeartRateBpm: Int? = null,
    val steps: Long = 0L,
    val activeCaloriesKcal: Double = 0.0,
    val maxPressureDropHpa: Float? = null,
    /** Recording was interrupted or damaged, so parts of the hike may be missing. */
    val incomplete: Boolean = false,
)

/**
 * Everything bundled when a hike ends (watch -> phone). Sent as a DataClient Asset because
 * DataItems cap at ~100 KB; a long hike's track easily exceeds that.
 */
@Serializable
data class HikePackage(
    val schemaVersion: Int = SCHEMA_VERSION,
    val summary: HikeSummary,
    val track: List<TrackPoint>,
    val waypoints: List<Waypoint> = emptyList(),
    /** Telemetry samples decimated (e.g. every 10 s) for logbook charts and heatmaps. */
    val telemetrySamples: List<WatchTelemetry> = emptyList(),
    /** GPX 1.1 export of the walked track + waypoints (shareable / used in overdue SMS link). */
    val gpxXml: String? = null,
    /** Times when nothing was recorded; the track must not be joined across them. */
    val gaps: List<TrackGap> = emptyList(),
    /** Journal lines that failed their checksum. */
    val damagedRecords: Int = 0,
) {
    companion object { const val SCHEMA_VERSION = 1 }
}

@Serializable
enum class GapReason { PAUSED, INTERRUPTED }

@Serializable
data class TrackGap(val startMs: Long, val endMs: Long, val reason: GapReason)
