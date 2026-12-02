package com.trailhead.wear.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BreadcrumbProjectorTest {
    @Test
    fun northSouthLineFitsHeightWithPadding() {
        val south = GeoPoint(45.5, -122.6)
        val north = GeoPoint(45.5 + 1000.0 / 110_540.0, -122.6) // 1000 m north
        val p = BreadcrumbProjector(listOf(south, north), 100f, 200f, 10f)

        val s = p.project(south.lat, south.lon)
        val n = p.project(north.lat, north.lon)
        assertEquals(10f, n.y, 0.5f)   // north is up, inside padding
        assertEquals(190f, s.y, 0.5f)
        assertEquals(50f, n.x, 0.5f)   // centered horizontally
    }

    @Test
    fun aspectRatioIsPreserved() {
        val a = GeoPoint(45.5, -122.6)
        val b = GeoPoint(45.5 + 500.0 / 110_540.0, -122.6 + 500.0 / (111_320.0 * Math.cos(Math.toRadians(45.5))))
        val p = BreadcrumbProjector(listOf(a, b), 200f, 200f, 0f)
        val pa = p.project(a.lat, a.lon)
        val pb = p.project(b.lat, b.lon)
        assertEquals(Math.abs(pb.x - pa.x), Math.abs(pb.y - pa.y), 1.5f)
    }

    @Test
    fun singlePointIsCenteredAndFinite() {
        val pt = GeoPoint(45.0, -122.0)
        val p = BreadcrumbProjector(listOf(pt), 100f, 100f, 8f)
        val out = p.project(pt.lat, pt.lon)
        assertEquals(50f, out.x, 0.5f)
        assertEquals(50f, out.y, 0.5f)
    }

    @Test
    fun emptyInputDoesNotCrash() {
        val p = BreadcrumbProjector(emptyList(), 100f, 100f, 8f)
        val out = p.project(0.0, 0.0)
        assertTrue(out.x.isFinite() && out.y.isFinite())
    }
}
