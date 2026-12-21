package com.trailhead.core.catalog

import com.trailhead.core.geo.TrackMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.StringReader

class GeometryCsvTest {
    private val line = PolylineCodec.encode(listOf(com.trailhead.core.geo.GeoPoint(45.7, -121.7), com.trailhead.core.geo.GeoPoint(45.71, -121.71)))

    private fun parse(vararg rows: String) =
        GeometryCsv.rows(StringReader((listOf("trail_id,polylines,points,fit_s,fit_w,fit_n,fit_e") + rows).joinToString("\n"))).toList()

    @Test
    fun aRowCarriesItsLinesAndZoomBox() {
        val row = parse("560,$line $line,4,45.69,-121.72,45.72,-121.69").single()
        assertEquals("560", row.trailId)
        assertEquals(2, PolylineCodec.decodeParts(row.polylines).size)
        assertEquals(4, row.points)
        assertEquals(45.69, row.fit!!.south, 1e-9)
        assertEquals(-121.69, row.fit!!.east, 1e-9)
    }

    @Test
    fun anImpossibleZoomBoxIsIgnoredButTheLinesAreKept() {
        val row = parse("1,$line,2,46.0,-121.0,45.0,-122.0").single() // south above north
        assertNull(row.fit)
        assertEquals(1, PolylineCodec.decodeParts(row.polylines).size)
    }

    @Test
    fun rowsWithoutLinesOrIdAreSkipped() {
        val rows = parse("1,$line,2,45,-122,46,-121", "2,,0,45,-122,46,-121", ",$line,2,45,-122,46,-121")
        assertEquals(listOf("1"), rows.map { it.trailId })
    }

    @Test
    fun theOptionalColumnsMayBeMissing() {
        val rows = GeometryCsv.rows(StringReader("trail_id,polylines\n7,$line")).toList()
        assertEquals("7", rows.single().trailId)
        assertNull(rows.single().fit)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aFileWithoutTheLinesColumnIsRefused() {
        GeometryCsv.rows(StringReader("trail_id,wkt\n1,LINESTRING (0 0, 1 1)")).toList()
    }

    @Test
    fun theRealWashingtonGeometryMatchesItsCatalogAndDrawsTheAcceptanceTrails() {
        val dir = listOf(File("../app/src/main/assets/catalog"), File("app/src/main/assets/catalog")).firstOrNull { it.isDirectory }
        val catalogFile = dir?.resolve("wa-hiking-catalog-v2.2.csv")
        val geometryFile = dir?.resolve("wa-hiking-geometry-v2.2.csv")
        assumeTrue("catalog files not found from this working directory", catalogFile?.exists() == true && geometryFile?.exists() == true)

        val records = catalogFile!!.reader(Charsets.UTF_8).use { CatalogCsv.parse("wa", it) }.records
        val rows = geometryFile!!.reader(Charsets.UTF_8).use { r -> GeometryCsv.rows(r).toList() }

        // The two files are a pair: every catalog trail has lines.
        val geometryIds = rows.map { it.trailId }.toSet()
        assertEquals("a trail id appears twice in the geometry file", rows.size, geometryIds.size)
        assertTrue("some catalog trails have no lines", geometryIds.containsAll(records.map { it.trailId }))
        assertTrue("expected about 7,540 trails with lines, got ${rows.size}", rows.size in 7_400..7_700)

        // Every row decodes, and its stated point count is true.
        val decoded = HashMap<String, List<List<com.trailhead.core.geo.GeoPoint>>>()
        for (row in rows) {
            assertTrue("illegal character in the lines of trail ${row.trailId}", row.polylines.all { it == ' ' || it in '?'..'~' })
            val parts = PolylineCodec.decodeParts(row.polylines)
            assertTrue("trail ${row.trailId} has no usable line", parts.isNotEmpty())
            assertEquals("point count of trail ${row.trailId}", row.points, parts.sumOf { it.size })
            decoded[row.trailId] = parts
            row.fit?.let {
                assertTrue(it.south > 45.0 && it.north < 49.5 && it.west > -125.0 && it.east < -116.5)
            }
        }

        // The lines are about as long as the catalog says (the catalog length was measured on the same lines).
        val ratios = records.filter { it.lengthMiles >= 0.5 }.map { record ->
            val parts = decoded.getValue(record.trailId)
            val miles = parts.sumOf { part -> part.zipWithNext().sumOf { (a, b) -> TrackMath.distanceM(a.lat, a.lon, b.lat, b.lon) } } / 1609.344
            miles / record.lengthMiles
        }
        val within = ratios.count { it in 0.9..1.02 }.toDouble() / ratios.size
        assertTrue("only ${(within * 100).toInt()}% of lengths agree with the lines", within >= 0.99)

        // The five acceptance trails: where their lines must be (a tolerance of 0.002 degrees is about 200 m).
        class Expect(val name: String, val south: Double, val west: Double, val north: Double, val east: Double)
        val expected = listOf(
            Expect("Dog Mountain Trail", 45.6993, -121.7117, 45.7172, -121.6992),
            Expect("Three Corner Rock Trail", 45.6976, -122.1209, 45.7340, -122.0484),
            Expect("Lake Serene Trail", 47.7851, -121.5781, 47.8073, -121.5580),
            Expect("Mailbox Peak Trail", 47.4613, -121.6726, 47.4704, -121.6393),
            Expect("Ape Canyon Trail", 46.1654, -122.1351, 46.1957, -122.0922),
        )
        val tolerance = 0.002
        for (e in expected) {
            val record = records.single { it.name == e.name }
            val row = rows.single { it.trailId == record.trailId }
            val points = decoded.getValue(record.trailId).flatten()
            assertEquals("${e.name} south", e.south, points.minOf { it.lat }, tolerance)
            assertEquals("${e.name} north", e.north, points.maxOf { it.lat }, tolerance)
            assertEquals("${e.name} west", e.west, points.minOf { it.lon }, tolerance)
            assertEquals("${e.name} east", e.east, points.maxOf { it.lon }, tolerance)
            val fit = row.fit
            assertNotNull("${e.name} has no zoom box", fit)
            assertTrue("${e.name}: search point outside its zoom box",
                record.lat in (fit!!.south - 0.01)..(fit.north + 0.01) && record.lon in (fit.west - 0.01)..(fit.east + 0.01))
        }
    }

    @Test
    fun clusterColumnsAreReadAndDefaultToOnePlace() {
        val with = GeometryCsv.rows(StringReader("trail_id,polylines,clusters,spread_mi\n9,$line,7,303.5")).toList().single()
        assertEquals(7, with.clusters)
        assertEquals(303.5, with.spreadMiles, 1e-9)
        val without = GeometryCsv.rows(StringReader("trail_id,polylines\n9,$line")).toList().single()
        assertEquals(1, without.clusters)
        assertEquals(0.0, without.spreadMiles, 1e-9)
    }

    @Test
    fun theRealClusterColumnsFlagTheScatteredTrails() {
        val dir = listOf(File("../app/src/main/assets/catalog"), File("app/src/main/assets/catalog")).firstOrNull { it.isDirectory }
        val catalogFile = dir?.resolve("wa-hiking-catalog-v2.2.csv")
        val geometryFile = dir?.resolve("wa-hiking-geometry-v2.2.csv")
        assumeTrue("files not found from this working directory", catalogFile?.exists() == true && geometryFile?.exists() == true)

        val records = catalogFile!!.reader(Charsets.UTF_8).use { CatalogCsv.parse("wa", it) }.records
        val rows = geometryFile!!.reader(Charsets.UTF_8).use { r -> GeometryCsv.rows(r).toList() }
        val byTrail = rows.associateBy { it.trailId }
        fun row(name: String) = byTrail.getValue(records.single { it.name == name }.trailId)

        assertEquals(1, row("Dog Mountain Trail").clusters)
        assertEquals(0.0, row("Dog Mountain Trail").spreadMiles, 1e-9)
        assertEquals(2, row("Elk Creek Trail").clusters)
        assertTrue(row("Elk Creek Trail").spreadMiles > 300.0)
        assertEquals(7, row("Overlook Trail").clusters)
        // Even the Pacific Crest Trail is several separate clusters in this catalog.
        assertTrue(row("Pacific Crest Trail").clusters > 1)

        assertTrue("scattered trails: ${rows.count { it.clusters > 1 }}", rows.count { it.clusters > 1 } in 450..580)
        assertTrue("far apart: ${rows.count { it.spreadMiles >= 10.0 }}", rows.count { it.spreadMiles >= 10.0 } in 300..400)
    }
}
