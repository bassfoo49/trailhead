package com.trailhead.app.ui.map

import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.MapArea
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * A trail the user chose to look at from the Trails tab. The Hike map draws a marker there and moves to it once,
 * until the marker is cleared. (The catalog stores one representative point per trail, not its line.)
 */
internal object MapFocus {
    /**
     * [lines] are the trail's real pieces (empty if the catalog has none, in which case only a dot at [lat], [lon] is
     * drawn). [fit] is the box to zoom to. [key] must differ for each request so asking again zooms again.
     * [requestedAtMs] is only for the timing log.
     */
    data class Focus(
        val key: String,
        val label: String,
        val lat: Double,
        val lon: Double,
        val lines: List<List<GeoPoint>> = emptyList(),
        val fit: MapArea? = null,
        val requestedAtMs: Long = 0L,
    )

    private val _current = MutableStateFlow<Focus?>(null)
    val current: StateFlow<Focus?> = _current

    fun show(focus: Focus) {
        _current.value = focus
    }

    fun clear() {
        _current.value = null
    }
}
