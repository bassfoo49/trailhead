package com.trailhead.app.routes

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.trailhead.core.gpx.GpxParser
import com.trailhead.core.model.RouteSummary
import com.trailhead.core.model.SavedRoute
import com.trailhead.core.route.RouteBuilder
import com.trailhead.core.sync.PlannedDistance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID

sealed interface ImportResult {
    data class Success(val route: RouteSummary) : ImportResult
    data class Failure(val message: String) : ImportResult
}

/** The phone's imported routes and the one being followed. */
object RouteRepository {
    private const val PREFS = "trailhead"
    private const val ACTIVE_KEY = "activeRouteId"
    private const val FOLLOW_KEY = "followId"
    private const val CONFIRMED_KEY = "followConfirmed"
    private const val MAX_FILE_BYTES = 25 * 1024 * 1024

    private val _routes = MutableStateFlow<List<RouteSummary>>(emptyList())
    val routes: StateFlow<List<RouteSummary>> = _routes.asStateFlow()

    private val _activeRoute = MutableStateFlow<SavedRoute?>(null)
    val activeRoute: StateFlow<SavedRoute?> = _activeRoute.asStateFlow()

    private val _watchConfirmed = MutableStateFlow(false)
    /** True once the watch has acknowledged the planned distance of the current Follow. */
    val watchConfirmed: StateFlow<Boolean> = _watchConfirmed.asStateFlow()

    suspend fun refresh(context: Context) = withContext(Dispatchers.IO) {
        _watchConfirmed.value = prefs(context).getBoolean(CONFIRMED_KEY, false)
        val store = RouteStore(context.applicationContext)
        _routes.value = store.summaries()
        val id = activeId(context)
        _activeRoute.value = id?.let { store.load(it) }
        if (id != null && _activeRoute.value == null) setActiveId(context, null) // its file is gone
    }

    /** Saves a route built in the app (for example from an OpenStreetMap trail). */
    suspend fun load(context: Context, id: String): SavedRoute? =
        withContext(Dispatchers.IO) { RouteStore(context.applicationContext).load(id) }

    suspend fun add(context: Context, route: SavedRoute) = withContext(Dispatchers.IO) {
        val store = RouteStore(context.applicationContext)
        store.save(route)
        _routes.value = store.summaries()
    }

    suspend fun importGpx(context: Context, uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val bytes = readLimited(app, uri) ?: return@withContext ImportResult.Failure("That file could not be read, or it is too large.")
        val gpx = try {
            GpxParser.parse(ByteArrayInputStream(bytes))
        } catch (e: Exception) {
            return@withContext ImportResult.Failure("That does not look like a GPX file.")
        }
        val fallback = displayName(app, uri) ?: "Imported route"
        val route = RouteBuilder.build(gpx, fallback, UUID.randomUUID().toString(), System.currentTimeMillis())
            ?: return@withContext ImportResult.Failure("That file has no track or route to follow.")

        val store = RouteStore(app)
        store.save(route)
        _routes.value = store.summaries()
        ImportResult.Success(route.summary())
    }

    /** Starts following a route and sends it to the watch. True if the watch accepted it for delivery. */
    suspend fun follow(context: Context, id: String): Boolean {
        val app = context.applicationContext
        val route = withContext(Dispatchers.IO) { RouteStore(app).load(id) } ?: return false
        val followId = UUID.randomUUID().toString()
        withContext(Dispatchers.IO) {
            setActiveId(app, id)
            setFollow(app, followId) // before sending, so a quick acknowledgment is recognised
        }
        _activeRoute.value = route
        // A route with gaps or prohibited stretches is never sent as a flat line.
        val routeSent = if (route.safeAsFlatLine) RouteSync.send(app, route) else RouteSync.clearLine(app)
        val distanceSent = RouteSync.sendPlannedDistance(app, PlannedDistance.of(followId, id, route.distanceM))
        return routeSent && distanceSent
    }

    suspend fun stopFollowing(context: Context) {
        val app = context.applicationContext
        withContext(Dispatchers.IO) {
            setActiveId(app, null)
            setFollow(app, null)
        }
        _activeRoute.value = null
        RouteSync.clear(app)
    }

    suspend fun delete(context: Context, id: String) {
        val app = context.applicationContext
        if (_activeRoute.value?.id == id) stopFollowing(app)
        withContext(Dispatchers.IO) {
            val store = RouteStore(app)
            store.delete(id)
            _routes.value = store.summaries()
        }
    }

    /**
     * The name of the route being followed, read straight from disk. Used when the system wakes the app
     * to deliver a message and the screens (and so [refresh]) have not run. Call off the main thread.
     */
    fun activeRouteNameBlocking(context: Context): String? {
        val app = context.applicationContext
        val id = activeId(app) ?: return null
        return RouteStore(app).load(id)?.name
    }

    /** An acknowledgment from the watch. One for an earlier Follow is ignored. */
    @Synchronized
    fun onWatchAck(context: Context, followId: String) {
        if (prefs(context).getString(FOLLOW_KEY, null) != followId) return
        prefs(context).edit().putBoolean(CONFIRMED_KEY, true).apply()
        _watchConfirmed.value = true
    }

    @Synchronized
    private fun setFollow(context: Context, followId: String?) {
        prefs(context).edit().putString(FOLLOW_KEY, followId).putBoolean(CONFIRMED_KEY, false).apply()
        _watchConfirmed.value = false
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun activeId(context: Context): String? =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ACTIVE_KEY, null)

    private fun setActiveId(context: Context, id: String?) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (id == null) remove(ACTIVE_KEY) else putString(ACTIVE_KEY, id)
        }.apply()
    }

    private fun displayName(context: Context, uri: Uri): String? =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }

    private fun readLimited(context: Context, uri: Uri): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                if (total > MAX_FILE_BYTES) return@runCatching null
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        }
    }.getOrNull()
}
