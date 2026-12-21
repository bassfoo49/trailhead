package com.trailhead.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedTrailsTest {
    private fun trail(id: String, name: String, lat: Double, lon: Double) = TrailRecord(
        uid = "wa:$id", region = "wa", trailId = id, name = name, searchName = SearchText.indexText(name), lengthMiles = 2.0,
        lat = lat, lon = lon, fclass = "path", hiking = true, ref = null, osmId = null,
    )

    private val dog = trail("560", "Dog Mountain Trail", 45.708, -121.706)
    private val saved = SavedTrailMatching.snapshot(dog, "v2.2", 1_000L)

    @Test
    fun theSameTrailInTheSameCatalogMatchesById() {
        assertTrue(SavedTrailMatching.matches(saved, dog, "v2.2"))
    }

    @Test
    fun anIdFromAnOlderCatalogIsNotTrusted() {
        // After an update the id 560 can be a different trail: the version check stops it matching by id alone.
        val reused = trail("560", "Some Other Trail", 47.0, -121.0)
        assertFalse(SavedTrailMatching.matches(saved, reused, "v2.3"))
    }

    @Test
    fun theSameNameAndPlaceStillMatchesAfterTheIdChanges() {
        val renumbered = trail("4421", "Dog Mountain Trail", 45.709, -121.707)
        assertTrue(SavedTrailMatching.matches(saved, renumbered, "v2.3"))
    }

    @Test
    fun aSameNamedTrailInAnotherPlaceDoesNotMatch() {
        val elsewhere = trail("9", "Dog Mountain Trail", 48.5, -120.0)
        assertFalse(SavedTrailMatching.matches(saved, elsewhere, "v2.3"))
        assertFalse(SavedTrailMatching.matches(saved, elsewhere, "v2.2"))
    }

    @Test
    fun relinkPicksTheNearestSameNamedTrail() {
        val near = trail("1", "Dog Mountain Trail", 45.71, -121.71)
        val far = trail("2", "Dog Mountain Trail", 47.0, -120.0)
        val other = trail("3", "Different Trail", 45.708, -121.706)
        assertEquals("wa:1", SavedTrailMatching.relink(saved, listOf(far, other, near))!!.uid)
    }

    @Test
    fun relinkGivesUpWhenNothingIsNearEnough() {
        assertNull(SavedTrailMatching.relink(saved, listOf(trail("2", "Dog Mountain Trail", 47.0, -120.0))))
        assertNull(SavedTrailMatching.relink(saved, emptyList()))
    }

    @Test
    fun aSnapshotKeepsWhatIsNeededToFindTheTrailAgain() {
        assertEquals("Dog Mountain Trail", saved.name)
        assertEquals("v2.2", saved.catalogVersion)
        assertEquals(1_000L, saved.savedAtMs)
        assertEquals(45.708, saved.lat, 1e-9)
    }

    @Test
    fun savedTrailsSurviveBeingWrittenAndReadBack() {
        val list = listOf(saved, SavedTrail("wa:9", "Lake Serene Trail", "wa", 47.79, -121.57, "v2.2", 2_000L))
        assertEquals(list, SavedTrailsCodec.decode(SavedTrailsCodec.encode(list)))
    }

    @Test
    fun aDamagedFileReadsAsEmpty() {
        assertTrue(SavedTrailsCodec.decode("not json {").isEmpty())
        assertTrue(SavedTrailsCodec.decode("").isEmpty())
    }
}
