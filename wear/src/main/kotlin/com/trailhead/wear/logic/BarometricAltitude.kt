package com.trailhead.wear.logic

import kotlin.math.pow

/**
 * Barometric altitude that is anchored to GPS.
 *
 * Pressure alone gives "pressure altitude", which is off by tens to hundreds of metres whenever
 * the weather differs from the standard atmosphere. So the sea-level reference pressure is
 * calibrated from GPS altitude and then drifts slowly toward new GPS readings, which smooths GPS
 * noise while keeping the barometer's fast, precise response to real climbs.
 *
 * Until the first calibration there is no trustworthy absolute altitude, so [altitudeM] is null.
 */
class BarometricAltitude(private val alpha: Double = 0.01) {
    private var seaLevelHpa: Double? = null

    val isCalibrated: Boolean get() = seaLevelHpa != null

    /** Folds one (pressure, GPS altitude) pair into the sea-level reference. */
    fun calibrate(pressureHpa: Double, gpsAltitudeM: Double) {
        if (!pressureHpa.isFinite() || pressureHpa <= 0.0 || !gpsAltitudeM.isFinite()) return
        val ratio = 1.0 - gpsAltitudeM / SCALE_HEIGHT_M
        if (ratio <= 0.0) return
        val sample = pressureHpa / ratio.pow(EXPONENT)
        val current = seaLevelHpa
        seaLevelHpa = if (current == null) sample else current + alpha * (sample - current)
    }

    fun altitudeM(pressureHpa: Double): Double? {
        val reference = seaLevelHpa ?: return null
        if (!pressureHpa.isFinite() || pressureHpa <= 0.0) return null
        return SCALE_HEIGHT_M * (1.0 - (pressureHpa / reference).pow(1.0 / EXPONENT))
    }

    fun reset() {
        seaLevelHpa = null
    }

    private companion object {
        const val SCALE_HEIGHT_M = 44_330.0
        const val EXPONENT = 5.255
    }
}
