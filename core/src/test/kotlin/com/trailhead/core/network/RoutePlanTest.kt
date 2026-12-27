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

    @Test fun joiningTheStartOfALongerRouteIsRefused() {
        val plan = empty.with(segment(1, 2)).with(segment(2, 3))
        assertEquals(AddResult.Refused(Refusal.ONLY_AT_START), plan.add(segment(1, 4)))
    }

    private fun needs(vararg c: Confirm) = AddResult.NeedsConfirmation(c.toList())

    @Test fun prohibitedAndDisconnectedNeedBothAgreements() {
        val plan = empty.with(segment(1, 2))
        val far = segment(8, 9, "prohibited")
        assertEquals(needs(Confirm.PROHIBITED, Confirm.DISCONNECTED), plan.add(far))
        assertEquals(needs(Confirm.DISCONNECTED), plan.add(far, setOf(Confirm.PROHIBITED)))
        assertEquals(needs(Confirm.PROHIBITED), plan.add(far, setOf(Confirm.DISCONNECTED)))
        assertEquals(needs(Confirm.RESTRICTED), plan.add(segment(2, 3, "restricted")))
        assertEquals(needs(Confirm.RESTRICTED), plan.add(segment(2, 3, "discouraged")))
    }

    @Test fun gapsAndProhibitedStretchesAreSaved() {
        val added = empty.with(segment(1, 2))
            .add(segment(8, 9, "prohibited"), setOf(Confirm.PROHIBITED, Confirm.DISCONNECTED))
        val route = (added as AddResult.Added).plan.toSavedRoute("id", "n", 0)!!
        assertEquals(listOf(2), route.sectionStarts)
        assertEquals(listOf(route.points.drop(2)), route.prohibitedParts())
        assertEquals(false, route.safeAsFlatLine)
        assertEquals(222.4, route.distanceM, 1.0) // the gap is not counted
        assertEquals(listOf(true, false), added.plan.reversed().legs.map { it.prohibited })
        assertEquals(listOf(false, true), added.plan.reversed().legs.map { it.startsSection })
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

    @Test fun trimsBothEndsWithoutInventingGeometry() {
        val plan = empty.with(segment(1, 2)).startAt(25.0)!!.endAt(75.0)!!
        assertEquals(50.0, plan.distanceM, 0.01)
        assertEquals(listOf(45.00125, 45.00175), plan.points().map { Math.round(it.lat * 1e5) / 1e5 })
        assertEquals(null, plan.legs.single().endNode)
        assertEquals(null, plan.endAt(10.0))
    }

    @Test fun partwayIsNotAJunction() {
        val plan = empty.with(segment(1, 2)).endAt(50.0)!!
        assertEquals(needs(Confirm.DISCONNECTED), plan.add(segment(2, 3)))
        val onward = (plan.add(segment(1, 2), tapM = 80.0) as AddResult.Added).plan
        assertEquals(2L, onward.legs.last().endNode)
        assertEquals(100.0, plan.turnBack().distanceM, 0.01)
        assertEquals(1L, plan.turnBack().legs.last().endNode)
    }

    @Test fun connectorsNeedTheirOwnAgreement() {
        val connector = segment(2, 3).copy(connectorSource = "way 1")
        val plan = empty.with(segment(1, 2))
        assertEquals(needs(Confirm.CONNECTOR), plan.add(connector))
        val added = (plan.add(connector, setOf(Confirm.CONNECTOR)) as AddResult.Added).plan
        assertEquals("way 1", added.toSavedRoute("i", "n", 0)!!.segments.last().connectorSource)
    }

    @Test fun locatesATap() {
        val (m, off) = segment(1, 2).locate(45.00125, -122.0)
        assertEquals(25.0, m, 0.5)
        assertEquals(0.0, off, 0.5)
    }

    @Test fun decodesDatabaseCoordinates() {
        val blob = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(450000000).putInt(-1220000000).array()
        assertEquals(listOf(RoutePoint(45.0, -122.0)), decodeCoordinates(blob))
    }
}
