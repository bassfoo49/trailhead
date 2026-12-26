package com.trailhead.core.network

import com.trailhead.core.model.RoutePoint
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class RoutePlanTest {
    private fun segment(from: Long, to: Long, access: String = "allowed") = NetworkSegment(
        "$from-$to", 1, from, to, 100.0,
        listOf(RoutePoint(45.0 + from * 0.001, -122.0), RoutePoint(45.0 + to * 0.001, -122.0)), access, "path",
    )

    private fun RoutePlan.with(s: NetworkSegment) = (add(s) as AddResult.Added).plan
    private val empty = RoutePlan("v1")

    @Test fun followsSharedNodesAndOrientsEachLeg() {
        val plan = empty.with(segment(1, 2)).with(segment(3, 2))
        assertEquals(listOf(true, false), plan.legs.map { it.forward })
        assertEquals(3, plan.points().size) // the shared node appears once
    }

    @Test fun firstLegTurnsToMeetTheSecond() {
        val plan = empty.with(segment(1, 2)).with(segment(1, 3))
        assertEquals(listOf(false, true), plan.legs.map { it.forward })
    }

    @Test fun refusals() {
        val plan = empty.with(segment(1, 2)).with(segment(2, 3))
        assertEquals(AddResult.Refused(Refusal.NOT_CONNECTED), plan.add(segment(8, 9)))
        assertEquals(AddResult.Refused(Refusal.ONLY_AT_START), plan.add(segment(1, 4)))
        assertEquals(AddResult.Refused(Refusal.ACCESS), plan.add(segment(3, 4, "prohibited")))
    }

    @Test fun reverseMovesTheActiveEnd() {
        val plan = empty.with(segment(1, 2)).with(segment(2, 3)).reversed().with(segment(1, 4))
        assertEquals(4L, plan.legs.last().endNode)
    }

    @Test fun backtrackingAndUndo() {
        val once = empty.with(segment(1, 2))
        val back = once.with(segment(1, 2))
        assertEquals(1L, back.legs.last().endNode)
        assertEquals(once, back.undo())
    }

    @Test fun savesGeometryAndDirection() {
        val route = empty.with(segment(1, 2)).reversed().toSavedRoute("id", "n", 0)!!
        assertEquals(listOf(45.002, 45.001), route.points.map { it.lat })
        assertEquals(100.0 to 0.0, route.segments.single().let { it.enterM to it.exitM })
        assertEquals(null, empty.toSavedRoute("id", "n", 0))
    }

    @Test fun decodesDatabaseCoordinates() {
        val blob = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(450000000).putInt(-1220000000).array()
        assertEquals(listOf(RoutePoint(45.0, -122.0)), decodeCoordinates(blob))
    }
}
