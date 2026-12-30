package com.trailhead.app.sync

import android.content.Context
import com.trailhead.app.photos.PhotoStore
import com.trailhead.core.live.LiveHikeTracker
import com.trailhead.core.model.HikeMeta
import com.trailhead.core.model.HikeSummary
import com.trailhead.core.model.WatchTelemetry
import com.trailhead.core.model.Waypoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Process-wide state fed by [WearListenerService] and read by the phone UI. */
object PhoneRepository {
    private val _telemetry = MutableStateFlow<WatchTelemetry?>(null)
    val telemetry: StateFlow<WatchTelemetry?> = _telemetry.asStateFlow()

    /** Phone wall-clock time the last telemetry packet arrived; 0 if none yet. */
    private val _lastTelemetryAtMs = MutableStateFlow(0L)
    val lastTelemetryAtMs: StateFlow<Long> = _lastTelemetryAtMs.asStateFlow()

    private val tracker = LiveHikeTracker()
    private val _live = MutableStateFlow(tracker.snapshot)

    /** The hike in progress as the phone sees it: phase, current numbers, track and elevation profile. */
    val live: StateFlow<LiveHikeTracker.Snapshot> = _live.asStateFlow()

    /** Pins dropped on the watch during the hike in progress (cleared when the hike's package arrives). */
    private val _liveWaypoints = MutableStateFlow<List<Waypoint>>(emptyList())
    val liveWaypoints: StateFlow<List<Waypoint>> = _liveWaypoints.asStateFlow()

    /** Pins captured on the phone during the hike in progress. */
    private val _phonePins = MutableStateFlow<List<Waypoint>>(emptyList())
    val phonePins: StateFlow<List<Waypoint>> = _phonePins.asStateFlow()

    /** Pin id -> photo file name, for the hike in progress. */
    private val _pinPhotos = MutableStateFlow<Map<String, String>>(emptyMap())
    val pinPhotos: StateFlow<Map<String, String>> = _pinPhotos.asStateFlow()

    private val _hikes = MutableStateFlow<List<HikeSummary>>(emptyList())
    val hikes: StateFlow<List<HikeSummary>> = _hikes.asStateFlow()

    fun onTelemetry(telemetry: WatchTelemetry) {
        _telemetry.value = telemetry
        _lastTelemetryAtMs.value = System.currentTimeMillis()
        synchronized(tracker) { _live.value = tracker.onTelemetry(telemetry) }
    }

    fun onWaypoint(waypoint: Waypoint) {
        _liveWaypoints.update { list -> if (list.any { it.id == waypoint.id }) list else list + waypoint }
    }

    /** A hike package was saved: its pins and photos now belong to the saved hike. */
    fun onHikeSaved(summaries: List<HikeSummary>, savedId: String) {
        // If the watch's final "ended" packet was missed, the finished hike arriving settles it:
        // the live view has been silent for a while, so it must be that hike.
        val silentMs = System.currentTimeMillis() - _lastTelemetryAtMs.value
        if (silentMs > 20_000L) {
            synchronized(tracker) {
                tracker.markEnded()
                _live.value = tracker.snapshot
            }
        }
        _hikes.value = summaries
        // A late hike must not clear what is on screen for a newer one.
        if (boundHikeId == null || boundHikeId == savedId) {
            _liveWaypoints.value = emptyList()
            _phonePins.value = emptyList()
            _pinPhotos.value = emptyMap()
        }
    }

    private var boundHikeId: String? = null

    /** Ties additions to the hike the watch is reporting. Returns true when that hike is new here. */
    fun bindHike(context: Context, id: String): Boolean {
        if (id == boundHikeId) return false
        boundHikeId = id
        val store = PendingHikeStore(context.applicationContext)
        if (!store.bind(id)) return false
        val now = store.load()
        _liveWaypoints.value = emptyList()
        _phonePins.value = now.phonePins
        _pinPhotos.value = now.pinPhotos
        return true
    }

    /**
     * Called once when a hike starts. The route being followed right now becomes the hike's trail name.
     * Runs on the listener's background thread, so it reads and writes files directly.
     */
    fun noteHikeStarted(context: Context) {
        val app = context.applicationContext
        val pending = PendingHikeStore(app)
        pending.save(pending.load().copy(trailName = com.trailhead.app.routes.RouteRepository.activeRouteNameBlocking(app)))
    }

    /** Hides the "hike complete" panel on the Hike tab. */
    fun dismissEndedHike() {
        synchronized(tracker) {
            tracker.clearEnded()
            _live.value = tracker.snapshot
        }
    }

    // ---- live pins and their photos (persisted until the hike's package arrives) ----

    suspend fun loadPending(context: Context) {
        val pending = withContext(Dispatchers.IO) { PendingHikeStore(context.applicationContext).load() }
        _phonePins.value = pending.phonePins
        _pinPhotos.value = pending.pinPhotos
    }

    suspend fun addPhonePin(context: Context, pin: Waypoint) {
        _phonePins.update { it + pin }
        persistPending(context)
    }

    /** Sets or clears (null) the photo on a live pin, deleting the one it replaces. */
    suspend fun setLivePinPhoto(context: Context, pinId: String, photo: String?) {
        val old = _pinPhotos.value[pinId]
        _pinPhotos.update { map -> if (photo == null) map - pinId else map + (pinId to photo) }
        persistPending(context)
        if (old != null && old != photo) withContext(Dispatchers.IO) { PhotoStore.delete(context.applicationContext, old) }
    }

    private suspend fun persistPending(context: Context) = withContext(Dispatchers.IO) {
        val store = PendingHikeStore(context.applicationContext)
        store.save(store.load().copy(phonePins = _phonePins.value, pinPhotos = _pinPhotos.value)) // keeps the route name
    }

    // ---- saved hikes ----

    suspend fun refreshHikes(context: Context) {
        val summaries = withContext(Dispatchers.IO) { HikeStore(context.applicationContext).summaries() }
        _hikes.value = summaries
    }

    suspend fun renameHike(context: Context, id: String, title: String) {
        withContext(Dispatchers.IO) { HikeStore(context.applicationContext).rename(id, title) }
        refreshHikes(context)
    }

    /** Moves the hike to the trash and updates the list. Returns false if nothing was found. */
    suspend fun deleteHike(context: Context, id: String): Boolean = withContext(Dispatchers.IO) {
        val store = HikeStore(context.applicationContext)
        val moved = store.moveToTrash(id)
        _hikes.value = store.summaries()
        moved
    }

    suspend fun restoreHike(context: Context, id: String) = withContext(Dispatchers.IO) {
        val store = HikeStore(context.applicationContext)
        store.restoreFromTrash(id)
        _hikes.value = store.summaries()
    }

    /** Called once an undo window has passed. */
    suspend fun purgeDeleted(context: Context, id: String) = withContext(Dispatchers.IO) {
        HikeStore(context.applicationContext).purgeFromTrash(id)
    }

    /** Anything still in the trash at app start was never undone. */
    suspend fun purgeAllDeleted(context: Context) = withContext(Dispatchers.IO) {
        HikeStore(context.applicationContext).purgeAllTrash()
    }
}
