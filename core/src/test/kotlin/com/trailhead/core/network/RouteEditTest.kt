package com.trailhead.core.network

import com.trailhead.core.model.RoutePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteEditTest {
    private fun segment(from: Long, to: Long, access: String = "allowed") = NetworkSegment(
        "$from-$to", 1, from, to, 100.0,
        listOf(RoutePoint(45.0 + from * 0.001, -122.0), RoutePoint(45.0 + to * 0.001, -122.0)), access, "path",
    )

    private val a = segment(1, 2)
    private val b = segment(8, 9, "prohibited")
    private val db = listOf(a, b).associateBy { it.id }

    // A gap, a prohibited stretch and a trimmed end: everything an edit has to keep.
    private val plan = ((RoutePlan("v1").add(a) as AddResult.Added).plan
        .add(b, setOf(Confirm.PROHIBITED, Confirm.DISCONNECTED)) as AddResult.Added).plan.endAt(50.0)!!
    private val route = plan.toSavedRoute("id", "name", 0)!!

    private fun ready(segments: Map<String, NetworkSegment> = db) =
        planFromSaved(route, segments, "v2") as EditLoad.Ready

    @Test fun reopensWithGeometryGapsAndProvenance() {
        val again = ready().plan.toSavedRoute("id", "name", 0)!!
        assertEquals(route.points, again.points)
        assertEquals(route.sectionStarts, again.sectionStarts)
        assertEquals(route.segments.map { it.copy(networkVersion = "v2") }, again.segments)
        assertEquals(0, ready().changedAccess)
    }

    @Test fun countsChangedAccess() =
        assertEquals(1, ready(db + (a.id to a.copy(access = "restricted"))).changedAccess)

    @Test fun refusesWhenItCouldMoveTheLine() {
        val moved = a.copy(points = listOf(RoutePoint(45.5, -122.0), a.points[1]))
        assertTrue(planFromSaved(route, db + (a.id to moved), "v2") is EditLoad.NotEditable)
        assertTrue(planFromSaved(route, db - b.id, "v2") is EditLoad.NotEditable)
        assertTrue(planFromSaved(route.copy(segments = emptyList()), db, "v2") is EditLoad.NotEditable)
    }

    @Test fun undoStopsAtTheOpenedRoute() {
        val draft = editDraft(route, ready().plan)
        assertFalse(draft.canUndo)
        val changed = draft.push(draft.plan.undo())
        assertEquals(draft.plan, changed.undo().plan)
        assertEquals("id", changed.editingRouteId)
    }
}
