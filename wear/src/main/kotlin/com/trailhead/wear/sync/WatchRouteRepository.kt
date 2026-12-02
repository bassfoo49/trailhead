package com.trailhead.wear.sync

import android.content.Context
import com.trailhead.core.sync.TrailCodec
import com.trailhead.core.sync.WatchRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** The route the phone sent for the breadcrumb screen. Kept on disk so it survives the app closing. */
object WatchRouteRepository {
    private val _route = MutableStateFlow<WatchRoute?>(null)
    val route: StateFlow<WatchRoute?> = _route.asStateFlow()

    private var loaded = false

    private fun file(context: Context) = File(context.applicationContext.filesDir, "active-route.json")

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val f = file(context)
        if (f.exists()) _route.value = runCatching { TrailCodec.decodeRoute(f.readBytes()) }.getOrNull()
    }

    @Synchronized
    fun set(context: Context, route: WatchRoute) {
        loaded = true
        file(context).writeBytes(TrailCodec.encode(route))
        _route.value = route
    }

    @Synchronized
    fun clear(context: Context) {
        loaded = true
        file(context).delete()
        _route.value = null
    }
}
