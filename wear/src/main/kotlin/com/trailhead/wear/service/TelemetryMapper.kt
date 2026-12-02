package com.trailhead.wear.service

import com.trailhead.core.model.HeartRateZone
import com.trailhead.core.model.StormAlertLevel
import com.trailhead.core.model.WatchTelemetry
import com.trailhead.wear.logic.HikeFormat
import com.trailhead.wear.logic.SunCalculator

/** Single place that turns a live [ExerciseSnapshot] into the packet shown on the watch and sent to the phone. */
object TelemetryMapper {
    const val DEFAULT_MAX_HR = 185

    fun fromSnapshot(
        s: ExerciseSnapshot,
        nowMs: Long,
        maxHr: Int = DEFAULT_MAX_HR,
        batteryPct: Int? = null,
    ): WatchTelemetry {
        val lat = s.latitude
        val lon = s.longitude
        val hr = s.heartRateBpm
        return WatchTelemetry(
            timestampMs = nowMs,
            exerciseState = s.state,
            heartRateBpm = hr,
            heartRateZone = if (hr != null) HeartRateZone.fromBpm(hr, maxHr) else HeartRateZone.REST,
            distanceM = s.distanceM,
            elapsedMovingMs = s.elapsedMovingMs,
            elevationGainM = s.elevationGainM,
            steps = s.steps,
            activeCaloriesKcal = s.activeKcal,
            paceSecPerKm = s.speedMps?.let { HikeFormat.paceSecPerKm(it) },
            baroAltitudeM = s.baroAltitudeM ?: s.gpsAltitudeM,
            pressureHpa = s.pressureHpa,
            pressureDeltaHpa = s.storm?.deltaHpa?.toFloat(),
            pressureWindowMinutes = s.storm?.windowMinutes?.takeIf { it > 0 } ?: 180,
            stormAlert = s.storm?.level ?: StormAlertLevel.NONE,
            latitude = lat,
            longitude = lon,
            minutesToSunset = if (lat != null && lon != null) SunCalculator.minutesToSunset(nowMs, lat, lon) else null,
            watchBatteryPct = batteryPct,
        )
    }
}
