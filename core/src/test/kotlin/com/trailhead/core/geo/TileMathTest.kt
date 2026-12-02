package com.trailhead.core.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos

class TileMathTest {
    @Test
    fun portlandTileCoordinates() {
        assertEquals(163, TileMath.tileX(-122.6784, 10))
        assertEquals(366, TileMath.tileY(45.5152, 10))
        assertEquals(10435, TileMath.tileX(-122.6784, 16))
        assertEquals(23441, TileMath.tileY(45.5152, 16))
    }

    @Test
    fun theWholeWorldIsOneTileAtZoomZeroAndFourAtZoomOne() {
        val world = MapArea(south = -85.0, west = -180.0, north = 85.0, east = 179.999)
        assertEquals(1L, TileMath.tilesAtZoom(world, 0))
        assertEquals(4L, TileMath.tilesAtZoom(world, 1))
        assertEquals(5L, TileMath.tileCount(world, 0, 1))
    }

    @Test
    fun aTinyAreaIsOneTile() {
        val tiny = MapArea(south = 45.5, west = -122.7, north = 45.5001, east = -122.6999)
        assertEquals(1L, TileMath.tilesAtZoom(tiny, 12))
    }

    @Test
    fun tenKilometreBoxAroundPortlandNeedsAbout800Tiles() {
        val lat = 45.5152
        val lon = -122.6784
        val dLat = 5_000.0 / 111_320.0
        val dLon = 5_000.0 / (111_320.0 * cos(Math.toRadians(lat)))
        val area = MapArea(lat - dLat, lon - dLon, lat + dLat, lon + dLon)
        assertEquals(807L, TileMath.tileCount(area, 8, 16))
    }

    @Test
    fun eachDeeperZoomRoughlyQuadruplesTheCount() {
        val area = MapArea(45.4, -122.8, 45.6, -122.5)
        val z14 = TileMath.tilesAtZoom(area, 14).toDouble()
        val z15 = TileMath.tilesAtZoom(area, 15).toDouble()
        assertTrue(z15 / z14 in 3.5..4.6)
    }

    @Test
    fun polarLatitudesAreClampedNotNaN() {
        val polar = MapArea(south = 80.0, west = -10.0, north = 90.0, east = 10.0)
        assertTrue(TileMath.tilesAtZoom(polar, 6) >= 1L)
    }
}
