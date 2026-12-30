package com.trailhead.core.model

import kotlinx.serialization.Serializable

/**
 * One sample of the walked track (also used for parsed GPX route points).
 *
 * Two altitudes are kept on purpose: GPS altitude is noisy (+/-10-30 m), the barometric
 * altitude is smooth but drifts with weather. The 3D viewer and elevation-gain math
 * prefer [altitudeBaroM] and fall back to [altitudeGpsM].
 */
@Serializable
data class TrackPoint(
    val timestampMs: Long,
    val latitude: Double,
    val longitude: Double,
    val altitudeGpsM: Double? = null,
    val altitudeBaroM: Double? = null,
    val horizontalAccuracyM: Float? = null,
    val speedMps: Float? = null,
    val heartRateBpm: Int? = null,
    /** The watch health service's elevation reading; its source is not documented to us. */
    val altitudeWatchM: Double? = null,
) {
    /** Best available altitude in meters, or null if neither source exists. */
    val bestAltitudeM: Double? get() = altitudeBaroM ?: altitudeGpsM ?: altitudeWatchM
}
