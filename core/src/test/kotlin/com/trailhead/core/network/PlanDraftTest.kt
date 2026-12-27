package com.trailhead.core.network

import com.trailhead.core.live.hikeLikelyRunning
import com.trailhead.core.model.RoutePoint
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanDraftTest {
    private val segment = NetworkSegment(
        "s", 1, 1, 2, 100.0, listOf(RoutePoint(45.0, -122.0), RoutePoint(45.001, -122.0)), "allowed", "path",
    )
    private val added = (RoutePlan("v").add(segment) as AddResult.Added).plan
    private val trimmed = added.endAt(50.0)!!
    private val draft = PlanDraft("v").push(added).push(trimmed)

    @Test fun undoReversesATrim() {
        assertEquals(trimmed, draft.plan)
        assertEquals(added, draft.undo().plan)
        assertFalse(draft.undo().undo().canUndo)
    }

    @Test fun clearingCanBeUndone() = assertEquals(trimmed, draft.push(RoutePlan("v")).undo().plan)

    @Test fun exactlyFiftyUndoStepsAfterALongSession() {
        // Alternate between two plans, so each state can be told apart.
        var long = PlanDraft("v")
        repeat(80) { long = long.push(if (it % 2 == 0) added else trimmed) }
        var steps = 0
        while (long.canUndo) { long = long.undo(); steps++ }
        assertEquals(50, steps)
        assertEquals(trimmed, long.plan) // the 30th of 80 changes, not an emptied plan
    }

    @Test fun survivesSaving() =
        assertEquals(draft.plan, Json.decodeFromString<PlanDraft>(Json.encodeToString(draft)).plan)

    @Test fun hikeMemoryExpires() {
        assertTrue(hikeLikelyRunning(1_000, 2_000))
        assertFalse(hikeLikelyRunning(0, 2_000))
        assertFalse(hikeLikelyRunning(1_000, 1_000 + 25L * 60 * 60 * 1000))
    }
}
