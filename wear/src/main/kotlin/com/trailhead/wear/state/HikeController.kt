package com.trailhead.wear.state

import com.trailhead.core.model.StormAlertLevel
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** What the UI needs from a hike source: the simulator or the real Health Services session. */
interface HikeController {
    val state: StateFlow<HikeUiState>
    /** Emits once each time the storm level escalates (UI turns this into haptics). */
    val stormEvents: SharedFlow<StormAlertLevel>

    fun startHike()
    fun togglePause()
    fun dropPin()
    fun endHike()
    fun newHike()
}
