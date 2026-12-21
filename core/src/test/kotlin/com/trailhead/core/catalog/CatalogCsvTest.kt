package com.trailhead.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.StringReader

class CatalogCsvTest {
    // The same column order as the real export, where search_lon comes before search_lat.
    private val header = "fid,osm_id,code,fclass,name,ref,oneway,maxspeed,layer,bridge,tunnel,trail_id,length,distance_miles,search_lon,search_lat,search_name"

    private fun parse(vararg rows: String) =
        CatalogCsv.parse("wa", StringReader((listOf(header) + rows).joinToString("\n")))

    @Test
    fun aRowBecomesATrailRecord() {
        val result = parse("1,\"1001\",5154,path,Dog Mountain Trail,,B,0,0,F,F,t1,0.03,2.123,-121.7,45.7,dog mountain trail")
        val t = result.records.single()
        assertEquals("wa:t1", t.uid)
        assertEquals("Dog Mountain Trail", t.name)
        assertEquals(2.123, t.lengthMiles, 1e-9) // the CSV's distance_miles is the trail's length
        assertEquals(45.7, t.lat, 1e-9)
        assertEquals(-121.7, t.lon, 1e-9)
        assertEquals(1001L, t.osmId)
        assertEquals(TrailKind.PATH, t.kind)
        assertTrue(t.hiking)
        assertTrue("dog" in t.searchName.split(' '))
    }

    @Test
    fun roadsAreKeptButFlagged() {
        val t = parse("1,\"2\",5142,track,Forest Road 4400-035,,B,0,0,F,F,t2,0.1,3.0,-121.7,45.7,x").records.single()
        assertFalse(t.hiking)
    }

    @Test
    fun junkAndImpossibleRowsAreSkipped() {
        val result = parse(
            "1,\"1\",5154,path,',,B,0,0,F,F,,0.1,0.1,-121.7,45.7,'",
            "2,\"2\",5154,path,Good Trail,,B,0,0,F,F,g,0.1,1.0,-121.7,45.7,good trail",
            "3,\"3\",5154,path,No Coordinates,,B,0,0,F,F,n,0.1,1.0,,,no coordinates",
            "4,\"4\",5154,path,Off Planet,,B,0,0,F,F,o,0.1,1.0,-121.7,95.0,off planet",
            "5,\"5\",5154,path,Null Island,,B,0,0,F,F,i,0.1,1.0,0,0,null island",
        )
        assertEquals(listOf("Good Trail"), result.records.map { it.name })
        assertEquals(4, result.skipped)
    }

    @Test
    fun aMissingTrailIdIsMadeFromTheName() {
        val t = parse("1,\"1\",5154,path,Lewis & Clark Trail,,B,0,0,F,F,,0.1,1.0,-121.7,45.7,x").records.single()
        assertEquals("wa:lewis_clark_trail", t.uid)
    }

    @Test
    fun aRepeatedTrailIdIsNotLost() {
        val result = parse(
            "1,\"1\",5154,path,Loop A,,B,0,0,F,F,same,0.1,1.0,-121.7,45.7,x",
            "2,\"2\",5154,path,Loop B,,B,0,0,F,F,same,0.1,1.0,-121.8,45.8,x",
        )
        assertEquals(listOf("wa:same", "wa:same~2"), result.records.map { it.uid })
    }

    @Test
    fun boundsCoverEveryAcceptedRecord() {
        val b = parse(
            "1,\"1\",5154,path,South Trail,,B,0,0,F,F,a,0.1,1.0,-122.0,45.6,x",
            "2,\"2\",5154,path,North Trail,,B,0,0,F,F,b,0.1,1.0,-121.0,48.9,x",
        ).bounds
        assertNotNull(b)
        assertEquals(45.6, b!!.south, 1e-9)
        assertEquals(48.9, b.north, 1e-9)
        assertEquals(-122.0, b.west, 1e-9)
        assertEquals(-121.0, b.east, 1e-9)
    }

    @Test
    fun theRegionIsPartOfTheUid() {
        val t = CatalogCsv.parse("or", StringReader("$header\n1,\"1\",5154,path,Some Trail,,B,0,0,F,F,s,0.1,1.0,-121.7,45.7,x")).records.single()
        assertEquals("or:s", t.uid)
        assertEquals("or", t.region)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aFileWithoutTheNeededColumnsIsRefused() {
        CatalogCsv.parse("wa", StringReader("name,something\nA Trail,1"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun anEmptyFileIsRefused() {
        CatalogCsv.parse("wa", StringReader(""))
    }

    @Test
    fun theRealWashingtonCatalogLoadsAndBehaves() {
        val file = listOf(
            File("../app/src/main/assets/catalog/wa-hiking-catalog-v2.2.csv"),
            File("app/src/main/assets/catalog/wa-hiking-catalog-v2.2.csv"),
        ).firstOrNull { it.exists() }
        assumeTrue("catalog file not found from this working directory", file != null)

        val result = file!!.reader(Charsets.UTF_8).use { CatalogCsv.parse("wa", it) }
        assertTrue("expected about 7,540 trails, got ${result.records.size}", result.records.size in 7_400..7_700)
        assertTrue(result.skipped in 1..100) // a couple of one-character names such as "#5" and "#8"
        assertEquals(result.records.size, result.records.map { it.uid }.toSet().size) // every uid is unique

        val bounds = result.bounds!!
        assertTrue(bounds.south > 45.0 && bounds.north < 49.5 && bounds.west > -125.0 && bounds.east < -116.5)

        val byName = result.records.groupBy { it.name }
        val dog = byName.getValue("Dog Mountain Trail").single()
        assertEquals(4.18, dog.lengthMiles, 0.05) // the length of all its pieces, measured on the real lines (the original export said 5.99: Web Mercator)
        assertEquals(498.6, byName.getValue("Pacific Crest Trail").single().lengthMiles, 2.0) // the Washington section, now a believable length
        assertEquals(85.5, byName.getValue("Wonderland Trail").single().lengthMiles, 1.0)
        assertTrue(dog.hiking)

        // Road-like names in this catalog (route codes, bridges, forest-service numbers) must be hidden, not lost.
        for (name in listOf("RD 2030", "Tolt Bridge", "NF-65 (abandoned)")) {
            assertFalse("$name should be hidden", byName.getValue(name).single().hiking)
        }
        // v2.1 has only paths, bridleways and footways, so about 6% of names are road-like.
        val share = result.records.count { it.hiking }.toDouble() / result.records.size
        assertTrue("hiking share was $share", share in 0.90..0.98)

        // Trails that earlier catalogs lost or never had. These are the reason v2.1 was adopted.
        val mustHave = listOf(
            "Mailbox Peak Trail", "Lake Serene Trail", "Lacamas Heritage Trail", "Pacific Crest Trail", "Ape Canyon Trail",
            "Spray Park Trail", "Rampart Ridge Trail", "Three Corner Rock Trail", "Kettle Crest Trail North #13N",
        )
        for (name in mustHave) {
            assertTrue("$name should be a hiking trail", byName.getValue(name).single().hiking)
        }
    }
}
