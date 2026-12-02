package com.trailhead.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class WaypointType { GENERIC, WATER, CAMP, VIEWPOINT, HAZARD, JUNCTION, TRAILHEAD, SOS }

@Serializable
enum class WaypointSource { WATCH, PHONE }

@Serializable
data class Waypoint(
    /** Client-generated UUID so a pin dropped offline on the watch dedupes when synced. */
    val id: String,
    val timestampMs: Long,
    val latitude: Double,
    val longitude: Double,
    val altitudeM: Double? = null,
    val label: String = "Pin",
    val type: WaypointType = WaypointType.GENERIC,
    val source: WaypointSource = WaypointSource.PHONE,
)
