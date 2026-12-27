package com.trailhead.core.network

import com.trailhead.core.geo.TrackMath
import com.trailhead.core.model.SavedRoute

sealed interface EditLoad {
    /** [changedAccess] counts paths whose access status differs from when the route was saved. */
    data class Ready(val plan: RoutePlan, val changedAccess: Int) : EditLoad

    data class NotEditable(val reason: String) : EditLoad
}

private const val SAME_PLACE_M = 2.0

/**
 * Turns a saved planned route back into a plan. It only succeeds if the current database draws exactly the line that
 * was saved, so editing can never move a part the user did not touch.
 */
fun planFromSaved(route: SavedRoute, segments: Map<String, NetworkSegment>, networkVersion: String): EditLoad {
    if (route.segments.isEmpty()) return EditLoad.NotEditable("Only routes planned in Trailhead can be edited.")
    val legs = route.segments.mapIndexed { i, ref ->
        val segment = segments[ref.segmentId]
            ?: return EditLoad.NotEditable("A path in this route is not in the installed database.")
        Leg(segment, ref.enterM, ref.exitM, startsSection = i > 0 && ref.firstPoint in route.sectionStarts)
    }
    val plan = RoutePlan(networkVersion, legs)
    val rebuilt = plan.points()
    val same = rebuilt.size == route.points.size && rebuilt.indices.all {
        val a = rebuilt[it]
        val b = route.points[it]
        TrackMath.distanceM(a.lat, a.lon, b.lat, b.lon) < SAME_PLACE_M
    }
    if (!same) return EditLoad.NotEditable("The installed database draws these paths differently, so editing is off.")
    val changed = route.segments.count { segments.getValue(it.segmentId).access != it.accessStatus }
    return EditLoad.Ready(plan, changed)
}

/** A draft holding a saved route. Undo goes back as far as the route as it was opened. */
fun editDraft(route: SavedRoute, plan: RoutePlan): PlanDraft =
    PlanDraft(plan.networkVersion, droppedOldest = true, editingRouteId = route.id, editingName = route.name)
        .push(plan)
