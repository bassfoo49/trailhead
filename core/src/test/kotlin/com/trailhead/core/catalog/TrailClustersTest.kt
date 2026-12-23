package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.MapArea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrailClustersTest {
    private fun piece(lat: Double, lon: Double) = listOf(GeoPoint(lat, lon), GeoPoint(lat, lon + 0.001))

    private val here = piece(45.0, -122.0)
    private val touching = piece(45.001, -122.0)
    private val faraway = piece(47.0, -120.0)
    private val scattered = listOf(here, faraway, touching)

    @Test
    fun piecesCloseTogetherAreOnePlace() {
        assertEquals(listOf(1, 2), TrailClusters.group(scattered).map { it.size }.sorted())
    }

    @Test
    fun theAreaIsThePlaceNearestTheFocus() {
        assertEquals(45.0, TrailClusters.areaNearest(scattered, GeoPoint(45.1, -122.0))!!.south, 1e-9)
        assertEquals(47.0, TrailClusters.areaNearest(scattered, GeoPoint(46.9, -120.0))!!.south, 1e-9)
    }

    @Test
    fun thereIsNothingToChooseWithoutAFocusOrWithOnePlace() {
        assertNull(TrailClusters.areaNearest(scattered, null))
        assertNull(TrailClusters.areaNearest(listOf(here, touching), GeoPoint(45.0, -122.0)))
    }

    @Test
    fun showOnMapUsesTheLocalPlaceExceptForLongTrails() {
        val stored = MapArea(47.0, -120.0, 47.0, -119.999)
        val focus = GeoPoint(45.0, -122.0)
        val short = fakeTrail("1", "Lake to Lake Trail", miles = 1.0)
        assertEquals(45.0, TrailClusters.mapFit(short, scattered, stored, focus)!!.south, 0.01)
        assertEquals(stored, TrailClusters.mapFit(short, scattered, stored, null))
        assertEquals(stored, TrailClusters.mapFit(fakeTrail("2", "Long Trail", miles = 90.0), scattered, stored, focus))
    }
}
