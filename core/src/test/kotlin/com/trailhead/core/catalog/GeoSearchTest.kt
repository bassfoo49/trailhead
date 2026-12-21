package com.trailhead.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoSearchTest {
    private val vancouver = 45.6387 to -122.6615

    @Test
    fun boundingBoxContainsEveryPointWithinTheRadius() {
        val box = GeoSearch.boundingBox(vancouver.first, vancouver.second, 15.0)
        // About 15 miles due north, south, east and west must all be inside.
        for (bearing in listOf(0.0, 90.0, 180.0, 270.0)) {
            val dLat = Math.cos(Math.toRadians(bearing)) * 14.9 / 69.0
            val dLon = Math.sin(Math.toRadians(bearing)) * 14.9 / (69.172 * Math.cos(Math.toRadians(vancouver.first)))
            val lat = vancouver.first + dLat
            val lon = vancouver.second + dLon
            assertTrue("bearing $bearing", lat in box.south..box.north && lon in box.west..box.east)
        }
    }

    @Test
    fun boundingBoxIsWiderInLongitudeThanLatitudeAwayFromTheEquator() {
        val box = GeoSearch.boundingBox(47.0, -122.0, 10.0)
        assertTrue((box.east - box.west) > (box.north - box.south))
    }

    @Test
    fun milesBetweenKnownPlaces() {
        // Seattle to Portland is about 145 miles as the crow flies.
        assertEquals(145.4, GeoSearch.milesBetween(47.6062, -122.3321, 45.5152, -122.6784), 1.0)
        assertEquals(0.0, GeoSearch.milesBetween(45.0, -122.0, 45.0, -122.0), 1e-9)
    }

    @Test
    fun aPointInTheCornerOfTheBoxIsBeyondTheRadius() {
        // The box is a square; its corner is about 1.41 times the radius away, which is why the exact check is needed.
        val box = GeoSearch.boundingBox(vancouver.first, vancouver.second, 15.0)
        val corner = GeoSearch.milesBetween(vancouver.first, vancouver.second, box.north, box.east)
        assertTrue(corner > 15.0)
    }
}
