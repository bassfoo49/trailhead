package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.StringReader

class LinksCsvTest {
    private fun parse(vararg rows: String) =
        LinksCsv.rows(StringReader((listOf("trail_a,trail_b,kind,lat,lon,shared") + rows).joinToString("\n"))).toList()

    @Test
    fun aRowIsOnePlaceWhereTwoTrailsMeet() {
        val row = parse("4266,4605,junction,45.731812,-122.048441,1").single()
        assertEquals("4266", row.trailA)
        assertEquals("4605", row.trailB)
        assertEquals("junction", row.kind)
        assertEquals(45.731812, row.lat, 1e-9)
        assertEquals(1, row.shared)
    }

    @Test
    fun brokenRowsAreSkipped() {
        val rows = parse(
            "1,2,junction,45.0,-122.0,1",
            "3,3,junction,45.0,-122.0,1", // a trail cannot meet itself
            "4,5,junction,abc,-122.0,1",
            "6,7,junction,95.0,-122.0,1", // impossible latitude
            ",8,junction,45.0,-122.0,1",
        )
        assertEquals(listOf("1"), rows.map { it.trailA })
    }

    @Test
    fun theOptionalColumnsMayBeMissing() {
        val row = LinksCsv.rows(StringReader("trail_a,trail_b,lat,lon\n1,2,45.0,-122.0")).toList().single()
        assertEquals("junction", row.kind)
        assertEquals(1, row.shared)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aFileWithoutTheTrailColumnsIsRefused() {
        LinksCsv.rows(StringReader("a,b,lat,lon\n1,2,45.0,-122.0")).toList()
    }

    @Test
    fun theRealLinksAgreeWithTheCatalogAndTheThreeCornerRockAcceptanceChain() {
        val dir = listOf(File("../app/src/main/assets/catalog"), File("app/src/main/assets/catalog")).firstOrNull { it.isDirectory }
        val catalogFile = dir?.resolve("wa-hiking-catalog-v2.2.csv")
        val linksFile = dir?.resolve("wa-hiking-links-v2.2.csv")
        assumeTrue("files not found from this working directory", catalogFile?.exists() == true && linksFile?.exists() == true)

        val records = catalogFile!!.reader(Charsets.UTF_8).use { CatalogCsv.parse("wa", it) }.records
        val links = linksFile!!.reader(Charsets.UTF_8).use { LinksCsv.rows(it).toList() }
        val byId = records.associateBy { it.trailId }

        assertTrue("expected about 7,300 places, got ${links.size}", links.size in 7_000..7_700)
        assertTrue(links.all { it.kind == "junction" })
        assertTrue("a link names a trail that is not in the catalog", links.all { it.trailA in byId && it.trailB in byId })
        assertTrue("trail_a must be the smaller id", links.all { it.trailA.toInt() < it.trailB.toInt() })
        assertTrue("a place in Washington was expected", links.all { it.lat in 45.0..49.5 && it.lon in -125.0..-116.5 })

        fun neighbours(id: String) = (links.filter { it.trailA == id }.map { it.trailB } + links.filter { it.trailB == id }.map { it.trailA }).toSet()
        fun id(name: String) = records.single { it.name == name }.trailId

        // The acceptance chain: Three Corner Rock, then its North trail, then the Pacific Crest Trail.
        val corner = id("Three Corner Rock Trail")
        val north = id("Three Corner Rock Trail-North")
        val pct = id("Pacific Crest Trail")
        assertTrue("Three Corner Rock must meet its North trail", north in neighbours(corner))
        assertTrue("the North trail must meet the Pacific Crest Trail", pct in neighbours(north))
        assertFalse("Three Corner Rock does not touch the Pacific Crest Trail directly", pct in neighbours(corner))
        assertEquals(setOf(north), neighbours(corner))

        // Hubs, and a trail that meets nothing.
        assertEquals(182, neighbours(pct).size)
        assertEquals(59, neighbours(id("Boundary Trail")).size)
        assertEquals(0, neighbours(id("Klickitat Trail")).size)
        assertEquals(3, neighbours(id("Dog Mountain Trail")).size)
        assertEquals(1, neighbours(id("Mailbox Peak Trail")).size)

        // The list the page will show for the Pacific Crest Trail, seen from the junction with the North trail.
        val pctRecord = byId.getValue(pct)
        val pctLinks = links.filter { pct == it.trailA || pct == it.trailB }.map { l ->
            TrailLink(byId.getValue(if (l.trailA == pct) l.trailB else l.trailA), l.lat, l.lon, l.shared)
        }
        val fromJunction = ConnectionList.build(pctRecord, pctLinks, reference = GeoPoint(45.7363, -122.0431), includeRoads = true)
        assertEquals(182, fromJunction.size)
        assertEquals("Three Corner Rock Trail-North", fromJunction.first().other.name)
        assertEquals("Snag Creek Trail", fromJunction[1].other.name)
        val alphabetical = ConnectionList.build(pctRecord, pctLinks, reference = null, includeRoads = true)
        assertEquals(alphabetical.map { it.other.name.lowercase() }.sorted(), alphabetical.map { it.other.name.lowercase() })
    }
}
