package com.trailhead.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ExerciseState { IDLE, PREPARING, ACTIVE, PAUSED, ENDING, ENDED }

@Serializable
enum class StormAlertLevel { NONE, WATCH, WARNING }

/**
 * Compact packet streamed watch -> phone ~1 Hz (MessageClient) during an active hike.
 * Keep it small: the encoded JSON should stay well under ~1 KB.
 */
@Serializable
data class WatchTelemetry(
    val timestampMs: Long,
    val exerciseState: ExerciseState = ExerciseState.IDLE,

    // Heart rate
    val heartRateBpm: Int? = null,
    val heartRateZone: HeartRateZone = HeartRateZone.REST,

    // Cumulative workout metrics
    val distanceM: Double = 0.0,
    val elapsedMovingMs: Long = 0L,
    val elevationGainM: Double = 0.0,
    val elevationLossM: Double = 0.0,
    val steps: Long = 0L,
    val activeCaloriesKcal: Double = 0.0,
    val paceSecPerKm: Double? = null,

    // Barometer / storm monitor
    val baroAltitudeM: Double? = null,
    val pressureHpa: Float? = null,
    /** Pressure change over the rolling window (negative = falling). */
    val pressureDeltaHpa: Float? = null,
    val pressureWindowMinutes: Int = 180,
    val stormAlert: StormAlertLevel = StormAlertLevel.NONE,

    // Last fix known to the watch (may be null before first fix)
    val latitude: Double? = null,
    val longitude: Double? = null,

    /** Minutes until sunset from the offline NOAA calc; null if no fix yet. */
    val minutesToSunset: Int? = null,
    val watchBatteryPct: Int? = null,
    /** The hike being recorded, so the phone can tell hikes apart. */
    val hikeId: String? = null,
) {
    /** Pace in min/mi for the HUD, or null when not moving. */
    val paceMinPerMile: Double? get() = paceSecPerKm?.let { it * 1.609344 / 60.0 }
}
