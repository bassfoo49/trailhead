package com.trailhead.core.osm

import com.trailhead.core.geo.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WayStitcherTest {
    private fun p(i: Int) = GeoPoint(45.0, -122.0 + i * 0.001) // points along a line going east

    private fun lons(line: List<GeoPoint>) = line.map { Math.round((it.lon + 122.0) / 0.001).toInt() }

    @Test
    fun anEmptyOrUselessInputGivesNothing() {
        assertTrue(WayStitcher.stitch(emptyList()).isEmpty())
        assertTrue(WayStitcher.stitch(listOf(listOf(p(0)))).isEmpty())
    }

    @Test
    fun aSinglePieceIsReturnedAsIs() {
        assertEquals(listOf(0, 1, 2), lons(WayStitcher.stitch(listOf(listOf(p(0), p(1), p(2))))))
    }

    @Test
    fun piecesInAnyOrderAndDirectionJoinIntoOneLine() {
        val a = listOf(p(0), p(1))
        val c = listOf(p(1), p(2))
        val b = listOf(p(3), p(2)) // runs the wrong way
        val line = lons(WayStitcher.stitch(listOf(a, b, c)))
        assertEquals(listOf(0, 1, 2, 3), line)
    }

    @Test
    fun piecesCanAttachToTheStartAsWellAsTheEnd() {
        val middle = listOf(p(2), p(3))
        val before = listOf(p(1), p(2))
        val after = listOf(p(3), p(4))
        val line = lons(WayStitcher.stitch(listOf(middle, after, before)))
        assertEquals(listOf(1, 2, 3, 4), line)
    }

    @Test
    fun aPieceThatMustBeTurnedToAttachAtTheStartIsTurned() {
        val middle = listOf(p(2), p(3))
        val before = listOf(p(2), p(1)) // runs away from the join
        assertEquals(listOf(1, 2, 3), lons(WayStitcher.stitch(listOf(middle, before))))
    }

    @Test
    fun aGapIsBridgedNotDropped() {
        val a = listOf(p(0), p(1))
        val b = listOf(p(5), p(6))
        assertEquals(listOf(0, 1, 5, 6), lons(WayStitcher.stitch(listOf(a, b))))
    }
}
