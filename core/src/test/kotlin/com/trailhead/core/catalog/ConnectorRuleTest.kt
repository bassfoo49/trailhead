package com.trailhead.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ConnectorRuleTest {
    private fun record(id: String, name: String) =
        fakeTrail(id, name, hiking = TrailClassifier.isHiking(name, "path")).copy(fclass = "path")

    private fun meet(a: String, b: String) = LinkRow(a, b, "junction", 45.0, -122.0, 1)

    @Test
    fun onlyAnUrbanWordCountsAsAmbiguous() {
        listOf("McEnry Bridge", "Airport Escalator", "Stairway to Heaven", "Skybridge").forEach {
            assertTrue(it, TrailClassifier.hiddenOnlyByUrbanWord(it, "path"))
        }
        // Hidden for another reason as well, or not hidden at all.
        listOf("Bridge Street", "Forest Road Bridge", "Burnt Bridge Creek Trail", "Dog Mountain Trail", "RD 2030").forEach {
            assertFalse(it, TrailClassifier.hiddenOnlyByUrbanWord(it, "path"))
        }
    }

    @Test
    fun aBridgeThatJoinsAHikingTrailIsShownAndAnUnconnectedOneIsNot() {
        val records = listOf(record("1", "McEnry Bridge"), record("2", "Lacamas Creek Trail"), record("3", "Interstate Bridge"))
        assertEquals(setOf("wa:1"), ConnectorRule.promoted(records, listOf(meet("1", "2"))))
    }

    @Test
    fun roadsStayHiddenEvenWhereTheyMeetATrail() {
        val records = listOf(record("1", "Bridge Street"), record("2", "RD 2030"), record("3", "Lacamas Creek Trail"))
        assertTrue(ConnectorRule.promoted(records, listOf(meet("1", "3"), meet("2", "3"))).isEmpty())
    }

    @Test
    fun promotionDoesNotSpreadFromOnePromotedRecordToAnother() {
        val records = listOf(record("1", "East Bridge"), record("2", "West Bridge"), record("3", "Creek Trail"))
        assertEquals(setOf("wa:1"), ConnectorRule.promoted(records, listOf(meet("1", "3"), meet("1", "2"))))
    }

    @Test
    fun theRealCatalogPromotesTheTrailFeaturesAndNotTheRoadBridge() {
        val dir = listOf(File("../app/src/main/assets/catalog"), File("app/src/main/assets/catalog")).firstOrNull { it.isDirectory }
        val catalog = dir?.resolve("wa-hiking-catalog-v2.2.csv")
        val linksFile = dir?.resolve("wa-hiking-links-v2.2.csv")
        assumeTrue("files not found from this working directory", catalog?.exists() == true && linksFile?.exists() == true)

        val records = catalog!!.reader(Charsets.UTF_8).use { CatalogCsv.parse("wa", it) }.records
        val links = linksFile!!.reader(Charsets.UTF_8).use { LinksCsv.rows(it).toList() }
        val promoted = ConnectorRule.promoted(records, links)
        fun uid(name: String) = records.first { it.name == name }.uid

        assertTrue(uid("McEnry Bridge") in promoted)
        assertTrue(uid("Airport Escalator") in promoted)
        assertFalse(uid("Interstate Bridge") in promoted)
        assertTrue("promoted ${promoted.size}", promoted.size in 30..40)
    }
}
