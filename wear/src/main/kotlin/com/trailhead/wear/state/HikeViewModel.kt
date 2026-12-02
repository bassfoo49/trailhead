package com.trailhead.wear.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trailhead.core.model.ExerciseState
import com.trailhead.core.model.HeartRateZone
import com.trailhead.core.model.StormAlertLevel
import com.trailhead.core.model.TrackPoint
import com.trailhead.core.model.WatchTelemetry
import com.trailhead.core.model.Waypoint
import com.trailhead.core.model.WaypointSource
import com.trailhead.wear.logic.HikeFormat
import com.trailhead.wear.logic.StormDropDetector
import com.trailhead.wear.logic.SunCalculator
import com.trailhead.wear.sim.SimulatedHike
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Slice A: drives the HUD from [SimulatedHike] at 1 tick/sec, 60x time-lapse
 * (1 real second = 1 simulated minute) so the storm alert appears after about 75 seconds.
 */
class HikeViewModel : ViewModel(), HikeController {

    private var hike = SimulatedHike(startTimeMs = System.currentTimeMillis())
    private var detector = StormDropDetector()
    /** Hike clock: moving time. Stops while paused. */
    private var simElapsedMs = 0L

    /** World clock: wall time since the hike started. Never stops (sunset, timestamps, pins). */
    private var worldElapsedMs = 0L

    private val _state = MutableStateFlow(initialState())
    override val state: StateFlow<HikeUiState> = _state.asStateFlow()

    private val _stormEvents = MutableSharedFlow<StormAlertLevel>(extraBufferCapacity = 4)
    override val stormEvents: SharedFlow<StormAlertLevel> = _stormEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            while (isActive) {
                delay(TICK_MS)
                advance()
            }
        }
    }

    /** The simulator starts running immediately, so there is nothing to start. */
    override fun startHike() = Unit

    override fun togglePause() = _state.update { s ->
        val next = when (s.telemetry.exerciseState) {
            ExerciseState.ACTIVE -> ExerciseState.PAUSED
            ExerciseState.PAUSED -> ExerciseState.ACTIVE
            else -> s.telemetry.exerciseState
        }
        s.copy(telemetry = s.telemetry.copy(exerciseState = next))
    }

    override fun dropPin() = _state.update { s ->
        val lat = s.telemetry.latitude
        val lon = s.telemetry.longitude
        if (lat == null || lon == null) s
        else s.copy(
            waypoints = s.waypoints + Waypoint(
                id = UUID.randomUUID().toString(),
                timestampMs = s.telemetry.timestampMs,
                latitude = lat,
                longitude = lon,
                altitudeM = s.telemetry.baroAltitudeM,
                label = "Pin ${s.waypoints.size + 1}",
                source = WaypointSource.WATCH,
            )
        )
    }

    override fun endHike() = _state.update { s ->
        s.copy(telemetry = s.telemetry.copy(exerciseState = ExerciseState.ENDED))
    }

    override fun newHike() {
        hike = SimulatedHike(startTimeMs = System.currentTimeMillis())
        detector = StormDropDetector()
        simElapsedMs = 0L
        worldElapsedMs = 0L
        _state.value = initialState()
    }

    private fun advance() {
        // The world clock always runs, even while the hike is paused.
        worldElapsedMs += TICK_MS * TIME_SCALE
        val nowMs = hike.startTimeMs + worldElapsedMs

        val current = _state.value
        val exercise = current.telemetry.exerciseState
        if (exercise == ExerciseState.PAUSED) {
            _state.value = current.copy(telemetry = refreshClock(current.telemetry, nowMs))
            return
        }
        if (exercise != ExerciseState.ACTIVE) return

        simElapsedMs += TICK_MS * TIME_SCALE
        val sample = hike.sampleAt(simElapsedMs)
        val assessment = detector.update(sample.timestampMs, sample.pressureHpa, sample.gpsAltitudeM)
        val point = TrackPoint(
            timestampMs = nowMs,
            latitude = sample.latitude,
            longitude = sample.longitude,
            altitudeGpsM = sample.gpsAltitudeM,
            altitudeBaroM = sample.baroAltitudeM,
            horizontalAccuracyM = SIM_ACCURACY_M,
            speedMps = sample.speedMps.toFloat(),
            heartRateBpm = sample.heartRateBpm,
        )

        _state.value = current.copy(
            telemetry = buildTelemetry(sample, assessment, ExerciseState.ACTIVE, nowMs),
            track = appendTrack(current.track, point),
            storm = assessment,
            gpsAccuracyM = SIM_ACCURACY_M,
        )
        if (assessment.newlyEscalated) _stormEvents.tryEmit(assessment.level)
    }

    /** While paused only wall-clock-derived fields move; everything else is frozen. */
    private fun refreshClock(t: WatchTelemetry, nowMs: Long): WatchTelemetry {
        val lat = t.latitude
        val lon = t.longitude
        return t.copy(
            timestampMs = nowMs,
            minutesToSunset = if (lat != null && lon != null) {
                SunCalculator.minutesToSunset(nowMs, lat, lon)
            } else t.minutesToSunset,
        )
    }

    private fun initialState(): HikeUiState {
        val first = hike.sampleAt(0L)
        return HikeUiState(
            telemetry = buildTelemetry(first, null, ExerciseState.ACTIVE, hike.startTimeMs + worldElapsedMs),
            route = hike.route,
            track = emptyList(),
            waypoints = emptyList(),
            storm = null,
            maxHr = DEFAULT_MAX_HR,
            gpsAccuracyM = SIM_ACCURACY_M,
        )
    }

    private fun buildTelemetry(
        sample: SimulatedHike.Sample,
        assessment: StormDropDetector.Assessment?,
        exerciseState: ExerciseState,
        nowMs: Long,
    ): WatchTelemetry = WatchTelemetry(
        timestampMs = nowMs,
        exerciseState = exerciseState,
        heartRateBpm = sample.heartRateBpm,
        heartRateZone = HeartRateZone.fromBpm(sample.heartRateBpm, DEFAULT_MAX_HR),
        distanceM = sample.distanceM,
        elapsedMovingMs = sample.simElapsedMs,
        elevationGainM = sample.elevationGainM,
        steps = sample.steps,
        activeCaloriesKcal = sample.activeKcal,
        paceSecPerKm = HikeFormat.paceSecPerKm(sample.speedMps),
        baroAltitudeM = sample.baroAltitudeM,
        pressureHpa = sample.pressureHpa.toFloat(),
        pressureDeltaHpa = assessment?.deltaHpa?.toFloat(),
        pressureWindowMinutes = assessment?.windowMinutes?.takeIf { it > 0 } ?: 180,
        stormAlert = assessment?.level ?: StormAlertLevel.NONE,
        latitude = sample.latitude,
        longitude = sample.longitude,
        minutesToSunset = SunCalculator.minutesToSunset(nowMs, sample.latitude, sample.longitude),
    )

    /** Caps memory: when full, keep every other point (shape is preserved). */
    private fun appendTrack(track: List<TrackPoint>, point: TrackPoint): List<TrackPoint> {
        val base = if (track.size >= MAX_TRACK_POINTS) track.filterIndexed { i, _ -> i % 2 == 0 } else track
        return base + point
    }

    private companion object {
        const val TICK_MS = 1_000L
        const val TIME_SCALE = 60L
        const val DEFAULT_MAX_HR = 185
        const val SIM_ACCURACY_M = 8f
        const val MAX_TRACK_POINTS = 1_500
    }
}
