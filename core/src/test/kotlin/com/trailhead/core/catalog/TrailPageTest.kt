package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.StringReader

class TrailPageTest {
    private fun trail(name: String, miles: Double, hiking: Boolean = true) = TrailRecord(
        uid = "wa:1", region = "wa", trailId = "1", name = name, searchName = SearchText.indexText(name), lengthMiles = miles,
        lat = 45.0, lon = -122.0, fclass = "path", hiking = hiking, ref = null, osmId = null,
    )

    private fun geometry(clusters: Int = 1, spread: Double = 0.0) =
        TrailGeometry(listOf(listOf(GeoPoint(45.0, -122.0), GeoPoint(45.01, -122.01))), null, clusters, spread)

    @Test
    fun anOrdinaryConnectedTrailHasNoNotes() {
        assertTrue(TrailPage.notes(trail("Dog Mountain Trail", 4.18), geometry(), connectionCount = 3).isEmpty())
    }

    @Test
    fun theLongTrailThresholdIsTwentyFiveMiles() {
        assertFalse(TrailPage.isLong(trail("Loowit Trail", 24.9)))
        assertTrue(TrailPage.isLong(trail("Klickitat Trail", 29.38)))
        assertTrue(TrailPage.isLong(trail("Exactly", 25.0)))
    }

    @Test
    fun aLongTrailSaysItsLengthIsTheWholeTrailNotAHike() {
        val notes = TrailPage.notes(trail("Wonderland Trail", 85.5), geometry(), connectionCount = 30)
        assertEquals(1, notes.size)
        assertTrue(notes.single().startsWith("Long trail"))
        assertTrue(notes.single().contains("not for a hike"))
    }

    @Test
    fun aLongTrailInSeveralStretchesSaysItIsNotOneContinuousLine() {
        val notes = TrailPage.notes(trail("Pacific Crest Trail", 498.6), geometry(5, 162.2), connectionCount = 182)
        assertEquals(2, notes.size)
        assertTrue(notes[1].contains("5 separate stretches"))
        assertTrue(notes[1].contains("162 miles"))
        assertTrue(notes[1].contains("not one continuous line"))
    }

    @Test
    fun aScatteredShortTrailSaysItsNameIsUsedInSeveralPlaces() {
        val notes = TrailPage.notes(trail("Elk Creek Trail", 1.96), geometry(2, 338.8), connectionCount = 3)
        assertEquals(1, notes.size)
        assertTrue(notes.single().contains("2 separate places"))
        assertTrue(notes.single().contains("339 miles apart"))
    }

    @Test
    fun aTrailThatMeetsNothingSaysSo() {
        val notes = TrailPage.notes(trail("Klickitat Trail", 29.38), geometry(2, 7.6), connectionCount = 0)
        assertEquals(3, notes.size) // long, in two stretches, and no connections
        assertTrue(notes.last().startsWith("No mapped connections"))
    }

    @Test
    fun aRoadLikeTrailAndAMissingLineEachGetANote() {
        val notes = TrailPage.notes(trail("RD 2030", 0.22, hiking = false), geometry = null, connectionCount = 3)
        assertEquals(2, notes.size)
        assertTrue(notes[0].contains("road, street or city walkway"))
        assertTrue(notes[1].contains("no lines"))
    }

    @Test
    fun lengthsAreLabelledWithSensiblePrecision() {
        assertEquals("under 0.1 mi", TrailPage.lengthLabel(0.04))
        assertEquals("4.2 mi", TrailPage.lengthLabel(4.18))
        assertEquals("499 mi", TrailPage.lengthLabel(498.61))
    }

    @Test
    fun aConnectionLineSaysWhatMakesItUnusual() {
        val other = trail("Boundary trail", 4.9)
        val plain = Connection(other, places = 1, nearestMiles = 0.04, runsTogether = false, sameName = false)
        assertEquals("4.9 mi  \u00B7  junction right here", TrailPage.connectionLine(plain))
        val unusual = Connection(other, places = 3, nearestMiles = 2.0, runsTogether = true, sameName = true)
        assertEquals(
            "4.9 mi  \u00B7  junction 2.0 mi away  \u00B7  meets in 3 places  \u00B7  runs together  \u00B7  same name, different spelling",
            TrailPage.connectionLine(unusual),
        )
        assertEquals("4.9 mi", TrailPage.connectionLine(Connection(other, 1, null, false, false)))
    }

    @Test
    fun theOrderingIsExplained() {
        assertTrue(TrailPage.orderCaption("your location").contains("your location"))
        assertTrue(TrailPage.orderCaption(null).startsWith("Alphabetical"))
    }

    @Test
    fun theRealAcceptanceTrailsGetTheRightNotes() {
        val dir = listOf(File("../app/src/main/assets/catalog"), File("app/src/main/assets/catalog")).firstOrNull { it.isDirectory }
        val names = listOf("catalog", "geometry", "links").map { dir?.resolve("wa-hiking-$it-v2.2.csv") }
        assumeTrue("files not found from this working directory", names.all { it?.exists() == true })

        val records = names[0]!!.reader(Charsets.UTF_8).use { CatalogCsv.parse("wa", it) }.records
        val geometry = names[1]!!.reader(Charsets.UTF_8).use { r -> GeometryCsv.rows(r).toList() }.associateBy { it.trailId }
        val links = names[2]!!.reader(Charsets.UTF_8).use { LinksCsv.rows(it).toList() }
        val byId = records.associateBy { it.trailId }

        fun notesFor(name: String): List<String> {
            val trail = records.single { it.name == name }
            val row = geometry.getValue(trail.trailId)
            val mine = links.filter { trail.trailId == it.trailA || trail.trailId == it.trailB }.map { l ->
                TrailLink(byId.getValue(if (l.trailA == trail.trailId) l.trailB else l.trailA), l.lat, l.lon, l.shared)
            }
            val connections = ConnectionList.build(trail, mine, reference = null)
            val geo = TrailGeometry(listOf(listOf(GeoPoint(0.0, 0.0), GeoPoint(0.0, 0.0))), row.fit, row.clusters, row.spreadMiles)
            return TrailPage.notes(trail, geo, connections.size)
        }

        assertTrue(notesFor("Three Corner Rock Trail").isEmpty())
        assertTrue(notesFor("Three Corner Rock Trail-North").isEmpty())
        assertTrue(notesFor("Dog Mountain Trail").isEmpty())
        assertTrue(notesFor("Elk Creek Trail").single().contains("2 separate places"))
        val pct = notesFor("Pacific Crest Trail")
        assertTrue(pct[0].startsWith("Long trail") && pct[1].contains("5 separate stretches"))
        val klickitat = notesFor("Klickitat Trail")
        assertTrue(klickitat.first().startsWith("Long trail") && klickitat.last().startsWith("No mapped connections"))
        assertTrue(notesFor("RD 2030").any { it.contains("road, street or city walkway") })
        // Exactly the trails the plan counted as long.
        assertEquals(11, records.count { TrailPage.isLong(it) })
    }
}
