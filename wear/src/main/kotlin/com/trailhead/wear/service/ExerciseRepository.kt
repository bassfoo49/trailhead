package com.trailhead.wear.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-wide bridge: [ExerciseService] writes, the UI layer reads.
 * Lives as long as the process, so the HUD can reattach to a hike that kept running
 * while the activity was closed.
 */
object ExerciseRepository {
    private val _snapshot = MutableStateFlow(ExerciseSnapshot())
    val snapshot: StateFlow<ExerciseSnapshot> = _snapshot.asStateFlow()

    fun update(transform: (ExerciseSnapshot) -> ExerciseSnapshot) = _snapshot.update(transform)

    fun reset() {
        _snapshot.value = ExerciseSnapshot()
    }
}
