package com.trailhead.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WktTest {
    @Test
    fun readsALineString() {
        val parts = Wkt.parseLines("LINESTRING (-122.5 45.6, -122.51 45.61, -122.52 45.62)")
        assertEquals(1, parts.size)
        assertEquals(3, parts[0].size)
        assertEquals(45.6, parts[0][0].lat, 1e-9) // WKT is longitude first
        assertEquals(-122.5, parts[0][0].lon, 1e-9)
    }

    @Test
    fun readsEveryPartOfAMultiLineString() {
        val parts = Wkt.parseLines("MULTILINESTRING ((-122.5 45.6, -122.6 45.7), (-122.7 45.8, -122.8 45.9, -122.9 46.0))")
        assertEquals(listOf(2, 3), parts.map { it.size })
    }

    @Test
    fun anAltitudeValueIsIgnored() {
        val parts = Wkt.parseLines("LINESTRING Z (-122.5 45.6 120, -122.6 45.7 130)")
        assertEquals(2, parts[0].size)
        assertEquals(45.7, parts[0][1].lat, 1e-9)
    }

    @Test
    fun otherGeometriesAndGarbageGiveNothing() {
        assertTrue(Wkt.parseLines("POINT (-122.5 45.6)").isEmpty())
        assertTrue(Wkt.parseLines("").isEmpty())
        assertTrue(Wkt.parseLines("LINESTRING EMPTY").isEmpty())
    }

    @Test
    fun partsWithImpossibleCoordinatesLoseThoseCoordinates() {
        val parts = Wkt.parseLines("LINESTRING (-122.5 45.6, 500 600, -122.6 45.7)")
        assertEquals(2, parts[0].size)
    }
}
