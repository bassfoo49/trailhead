package com.trailhead.wear.service

import com.trailhead.core.model.ExerciseState
import com.trailhead.wear.logic.StormDropDetector

enum class GpsStatus { UNKNOWN, ACQUIRING, ACQUIRED, UNAVAILABLE }

/** Latest live metrics from the Health Services session, as written by [ExerciseService]. */
data class ExerciseSnapshot(
    val state: ExerciseState = ExerciseState.IDLE,
    val heartRateBpm: Int? = null,
    val distanceM: Double = 0.0,
    val steps: Long = 0L,
    val activeKcal: Double = 0.0,
    val elevationGainM: Double = 0.0,
    val speedMps: Double? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val gpsAltitudeM: Double? = null,
    val horizontalAccuracyM: Float? = null,
    /** Moving time from Health Services' active-duration checkpoint; freezes while paused. */
    val elapsedMovingMs: Long = 0L,
    /** Wall clock, refreshed every second even while paused (drives the sunset countdown). */
    val clockMs: Long = 0L,
    val gpsStatus: GpsStatus = GpsStatus.UNKNOWN,
    /** The journal could not be written: this hike is only in memory and may lose detail. */
    val journalFailed: Boolean = false,
    /** Latest barometer reading, null if the watch has no pressure sensor or none has arrived. */
    val pressureHpa: Float? = null,
    /** GPS-calibrated barometric altitude; null until the first good GPS fix calibrates it. */
    val baroAltitudeM: Double? = null,
    /** Latest storm-drop assessment from the background monitor. */
    val storm: StormDropDetector.Assessment? = null,
    /** True when the last telemetry packet reached the paired phone. */
    val phoneLinked: Boolean = false,
    /** True once the finished hike has been handed to the Data Layer for delivery to the phone. */
    val packageQueued: Boolean = false,
    /** User-facing problem to show on the pre-hike screen (permissions, startup failure...). */
    val message: String? = null,
)
