package com.trailhead.core.network

import kotlinx.serialization.Serializable

private const val MAX_UNDO = 50

/** A leg without its segment's geometry, which [PlanDraft] stores once. */
@Serializable
data class LegRef(val segmentId: String, val enterM: Double, val exitM: Double, val startsSection: Boolean = false)

/** The unsaved plan and the states before it, so any change can be undone, including a trim. */
@Serializable
data class PlanDraft(
    val networkVersion: String,
    val segments: Map<String, NetworkSegment> = emptyMap(),
    /** Oldest first; the last one is the current plan. */
    val states: List<List<LegRef>> = emptyList(),
    /** Older states have been discarded, so the first one kept is as far back as Undo goes. */
    val droppedOldest: Boolean = false,
    /** Set while a saved route is being edited. */
    val editingRouteId: String? = null,
    val editingName: String? = null,
) {
    val plan: RoutePlan
        get() = RoutePlan(
            networkVersion,
            states.lastOrNull().orEmpty().mapNotNull { r ->
                segments[r.segmentId]?.let { Leg(it, r.enterM, r.exitM, r.startsSection) }
            },
        )

    val canUndo get() = states.size > if (droppedOldest) 1 else 0

    fun push(next: RoutePlan): PlanDraft {
        val refs = next.legs.map { LegRef(it.segment.id, it.enterM, it.exitM, it.startsSection) }
        val history = states + listOf(refs)
        val kept = history.takeLast(MAX_UNDO + 1) // the current plan and 50 before it
        val all = segments + next.legs.associate { it.segment.id to it.segment }
        val used = kept.flatten().mapTo(HashSet()) { it.segmentId }
        return copy(
            segments = all.filterKeys { it in used },
            states = kept,
            droppedOldest = droppedOldest || history.size > MAX_UNDO,
        )
    }

    fun undo() = if (canUndo) copy(states = states.dropLast(1)) else this
}
