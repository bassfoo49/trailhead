package com.trailhead.core.route

import com.trailhead.core.gpx.GpxData
import com.trailhead.core.gpx.GpxPoint
import com.trailhead.core.gpx.GpxWaypoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteBuilderTest {
    /** 4 km north along a meridian, climbing 200 m in total with a little sensor noise. */
    private fun climb(n: Int = 2_000) = List(n) { i ->
        GpxPoint(lat = 45.0 + i * (0.036 / n), lon = -122.0, ele = 100.0 + 200.0 * i / n + if (i % 2 == 0) 0.8 else -0.8)
    }

    @Test
    fun distanceAndClimbComeFromTheFullDetailPoints() {
        val route = RouteBuilder.build(GpxData("Climb", climb(), emptyList()), "Fallback", "r1", 1L)!!
        assertEquals(4_000.0, route.distanceM, 40.0)
        assertEquals(200.0, route.elevationGainM, 15.0)
        assertTrue(route.elevationLossM < 15.0)
    }

    @Test
    fun theStoredLineIsThinnedButKeepsItsEnds() {
        val pts = climb()
        val route = RouteBuilder.build(GpxData("Climb", pts, emptyList()), "Fallback", "r1", 1L)!!
        assertTrue(route.points.size < pts.size)
        assertEquals(pts.first().lat, route.points.first().lat, 0.0)
        assertEquals(pts.last().lat, route.points.last().lat, 0.0)
    }

    @Test
    fun usesTheFileNameOrTheFallback() {
        assertEquals("Climb", RouteBuilder.build(GpxData("  Climb  ", climb(10), emptyList()), "Fallback", "r", 1L)!!.name)
        assertEquals("Fallback", RouteBuilder.build(GpxData(null, climb(10), emptyList()), "Fallback", "r", 1L)!!.name)
        assertEquals("Fallback", RouteBuilder.build(GpxData("   ", climb(10), emptyList()), "Fallback", "r", 1L)!!.name)
    }

    @Test
    fun aFileWithoutALineIsRejected() {
        assertNull(RouteBuilder.build(GpxData("Empty", emptyList(), emptyList()), "F", "r", 1L))
        assertNull(RouteBuilder.build(GpxData("One", listOf(GpxPoint(1.0, 1.0)), emptyList()), "F", "r", 1L))
    }

    @Test
    fun noElevationMeansNoClimbFigures() {
        val flat = List(50) { GpxPoint(45.0 + it * 0.0001, -122.0) }
        val route = RouteBuilder.build(GpxData("Flat", flat, emptyList()), "F", "r", 1L)!!
        assertEquals(0.0, route.elevationGainM, 0.0)
        assertTrue(!route.hasElevation)
    }

    @Test
    fun waypointsAreKept() {
        val gpx = GpxData("R", climb(10), listOf(GpxWaypoint(45.0, -122.0, 90.0, "Water")))
        val route = RouteBuilder.build(gpx, "F", "r", 1L)!!
        assertEquals(listOf("Water"), route.waypoints.map { it.name })
    }

    @Test
    fun theWatchGetsAtMostFiveHundredPoints() {
        val wiggly = List(5_000) { GpxPoint(45.0 + it * 0.00002, -122.0 + Math.sin(it / 30.0) * 0.002, 100.0) }
        val route = RouteBuilder.build(GpxData("W", wiggly, emptyList()), "F", "r", 1L)!!
        val watch = RouteBuilder.forWatch(route)
        assertTrue(watch.latLon.size / 2 <= RouteBuilder.MAX_WATCH_POINTS)
        assertEquals(0, watch.latLon.size % 2)
        assertEquals("W", watch.name)
        assertEquals(route.distanceM, watch.totalDistanceM, 0.001)
        assertNotNull(watch.latLon.firstOrNull())
    }

    @Test
    fun summaryMatchesTheRoute() {
        val route = RouteBuilder.build(GpxData("Climb", climb(100), emptyList()), "F", "id9", 7L)!!
        val s = route.summary()
        assertEquals("id9", s.id)
        assertEquals(route.points.size, s.pointCount)
        assertTrue(s.hasElevation)
    }
}
