package com.trailhead.core.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PolylineSimplifierTest {
    private fun line(n: Int) = List(n) { GeoPoint(45.0 + it * 0.0001, -122.0) } // a straight line going north

    @Test
    fun aStraightLineKeepsOnlyItsEnds() {
        assertEquals(listOf(0, 99), PolylineSimplifier.simplifyIndices(line(100), 1.0))
    }

    @Test
    fun aCornerIsKept() {
        val pts = listOf(
            GeoPoint(45.0, -122.0), GeoPoint(45.0005, -122.0), GeoPoint(45.001, -122.0), // north
            GeoPoint(45.001, -121.9995), GeoPoint(45.001, -121.999),                    // then east
        )
        val kept = PolylineSimplifier.simplifyIndices(pts, 2.0)
        assertTrue(2 in kept)
        assertEquals(0, kept.first())
        assertEquals(4, kept.last())
    }

    @Test
    fun aClosedLoopKeepsItsFarthestPoint() {
        val pts = listOf(
            GeoPoint(45.0, -122.0), GeoPoint(45.001, -122.0), GeoPoint(45.001, -121.999),
            GeoPoint(45.0, -121.999), GeoPoint(45.0, -122.0),
        )
        val kept = PolylineSimplifier.simplifyIndices(pts, 5.0)
        assertTrue(kept.size >= 3)
    }

    @Test
    fun tinyInputsAreReturnedAsIs() {
        assertEquals(listOf(0, 1), PolylineSimplifier.simplifyIndices(line(2), 1.0))
        assertEquals(listOf(0), PolylineSimplifier.simplifyIndices(line(1), 1.0))
        assertTrue(PolylineSimplifier.simplifyIndices(emptyList(), 1.0).isEmpty())
    }

    @Test
    fun limitToHonoursTheMaximumAndKeepsBothEnds() {
        // A wiggly path of 3000 points.
        val pts = List(3_000) { GeoPoint(45.0 + it * 0.00002, -122.0 + Math.sin(it / 20.0) * 0.001) }
        val kept = PolylineSimplifier.limitTo(pts, 100)
        assertTrue(kept.size <= 100)
        assertEquals(0, kept.first())
        assertEquals(2_999, kept.last())
        assertTrue(kept.zipWithNext().all { (a, b) -> b > a })
    }

    @Test
    fun limitToLeavesShortLinesAlone() {
        assertEquals(2, PolylineSimplifier.limitTo(line(50), 100).size)
    }
}
