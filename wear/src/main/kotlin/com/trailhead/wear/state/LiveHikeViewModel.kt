package com.trailhead.wear.state

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.trailhead.core.model.StormAlertLevel
import com.trailhead.core.model.TrackPoint
import com.trailhead.core.model.Waypoint
import com.trailhead.core.route.estimatedProgressPercent
import com.trailhead.core.sync.ProgressSlot
import com.trailhead.core.model.WaypointSource
import com.trailhead.wear.service.ExerciseRepository
import com.trailhead.wear.service.ExerciseService
import com.trailhead.wear.service.ExerciseSnapshot
import com.trailhead.wear.service.HikeRecorder
import com.trailhead.wear.service.TelemetryMapper
import com.trailhead.core.sync.WatchRoute
import com.trailhead.wear.sync.PhoneSync
import com.trailhead.wear.sync.WatchProgressRepository
import com.trailhead.wear.sync.WatchRouteRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Real-sensor source: live metrics come from [ExerciseService] via [ExerciseRepository], and the
 * recorded track, pins and heart-rate stats from [HikeRecorder]. Both are fed by the service, so
 * this class only displays them and forwards button presses; the hike keeps recording (and
 * syncing to the phone) whether or not this view model exists.
 */
class LiveHikeViewModel(application: Application) : AndroidViewModel(application), HikeController {

    private val repo = ExerciseRepository
    private val recorder = HikeRecorder.shared

    // The route's points are converted once per route, not once per second.
    private var cachedRoute: WatchRoute? = null
    private var cachedRoutePoints: List<TrackPoint> = emptyList()

    init {
        WatchRouteRepository.load(application) // a route sent earlier is on disk
        WatchProgressRepository.load(application)
    }

    override val state: StateFlow<HikeUiState> =
        combine(
            repo.snapshot, recorder.recording, WatchRouteRepository.route, WatchProgressRepository.slot,
        ) { snapshot, recording, route, progress ->
            buildUiState(snapshot, recording, route, progress)
        }.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            buildUiState(
                repo.snapshot.value, recorder.recording.value,
                WatchRouteRepository.route.value, WatchProgressRepository.slot.value,
            ),
        )

    // Storm haptics for live hikes come from the service itself, so this never emits.
    private val noStormEvents = MutableSharedFlow<StormAlertLevel>()
    override val stormEvents: SharedFlow<StormAlertLevel> = noStormEvents.asSharedFlow()

    override fun startHike() = ExerciseService.start(getApplication<Application>())

    override fun togglePause() {
        when (repo.snapshot.value.state) {
            com.trailhead.core.model.ExerciseState.ACTIVE -> ExerciseService.pause(getApplication<Application>())
            com.trailhead.core.model.ExerciseState.PAUSED -> ExerciseService.resume(getApplication<Application>())
            else -> Unit
        }
    }

    override fun endHike() = ExerciseService.end(getApplication<Application>())

    override fun dropPin() {
        val s = repo.snapshot.value
        val lat = s.latitude ?: return
        val lon = s.longitude ?: return
        val waypoint = Waypoint(
            id = UUID.randomUUID().toString(),
            timestampMs = if (s.clockMs > 0L) s.clockMs else System.currentTimeMillis(),
            latitude = lat,
            longitude = lon,
            altitudeM = s.baroAltitudeM ?: s.gpsAltitudeM,
            label = "Pin ${recorder.recording.value.waypoints.size + 1}",
            source = WaypointSource.WATCH,
        )
        recorder.addWaypoint(waypoint)
        // Best effort now; the finished hike's package carries every pin again, so none are lost.
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) { PhoneSync.sendWaypoint(app, waypoint) }
    }

    override fun newHike() {
        repo.reset()
        recorder.reset()
    }

    private fun routePoints(route: WatchRoute?): List<TrackPoint> {
        if (route == null) return emptyList()
        if (route !== cachedRoute) {
            cachedRoute = route
            cachedRoutePoints = List(route.latLon.size / 2) { i ->
                TrackPoint(timestampMs = 0L, latitude = route.latLon[2 * i], longitude = route.latLon[2 * i + 1])
            }
        }
        return cachedRoutePoints
    }

    private fun buildUiState(
        s: ExerciseSnapshot,
        r: HikeRecorder.Recording,
        route: WatchRoute?,
        progress: ProgressSlot,
    ): HikeUiState {
        val now = if (s.clockMs > 0L) s.clockMs else System.currentTimeMillis()
        val telemetry = TelemetryMapper.fromSnapshot(s, now)
        return HikeUiState(
            telemetry = telemetry,
            estimatedProgressPercent = estimatedProgressPercent(
                telemetry.distanceM, progress.distanceFor(r.startedAtMs.takeIf { it > 0L }),
            ),
            route = routePoints(route), // the route chosen on the phone; no longer drawn on Screen 3
            track = r.track,
            waypoints = r.waypoints,
            storm = s.storm,
            maxHr = TelemetryMapper.DEFAULT_MAX_HR,
            gpsAccuracyM = s.horizontalAccuracyM,
            avgHeartRateBpm = r.avgHeartRateBpm,
            peakHeartRateBpm = r.peakHeartRateBpm,
            phoneLinked = s.phoneLinked,
            packageQueued = s.packageQueued,
        )
    }
}
