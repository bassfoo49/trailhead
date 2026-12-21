package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionListTest {
    private fun trail(id: String, name: String, hiking: Boolean = true) = TrailRecord(
        uid = "wa:$id", region = "wa", trailId = id, name = name, searchName = SearchText.indexText(name), lengthMiles = 2.0,
        lat = 45.0, lon = -122.0, fclass = "path", hiking = hiking, ref = null, osmId = null,
    )

    private val own = trail("1", "Boundary Trail")
    private val near = trail("2", "Alder Trail")
    private val far = trail("3", "Zigzag Trail")
    private val together = trail("4", "Middle Trail")
    private val road = trail("5", "RD 2030", hiking = false)
    private val variant = trail("6", "Boundary trail")

    // Junctions lie due north of the reference point (45.0, -122.0); one degree of latitude is about 69 miles, so these are
    // roughly 0 and 3 miles (Alder), 11 (Middle), 21 (Boundary trail), 40 (Zigzag) and 0.1 (the road) away.
    private val links = listOf(
        TrailLink(near, 45.000, -122.0, 1),
        TrailLink(near, 45.044, -122.0, 1), // the same trail meets again, 3 miles away
        TrailLink(far, 45.58, -122.0, 1),
        TrailLink(together, 45.16, -122.0, 7), // 11 miles, runs together
        TrailLink(road, 45.001, -122.0, 1),
        TrailLink(variant, 45.30, -122.0, 1),
    )
    private val here = GeoPoint(45.0, -122.0)

    @Test
    fun eachTrailAppearsOnceHoweverOftenItMeetsThisOne() {
        val list = ConnectionList.build(own, links, here)
        assertEquals(1, list.count { it.other.uid == near.uid })
        assertEquals(2, list.first { it.other.uid == near.uid }.places)
    }

    @Test
    fun theNearestJunctionOrdersTheListWhenAReferencePointIsKnown() {
        val list = ConnectionList.build(own, links, here)
        assertEquals(listOf("Alder Trail", "Middle Trail", "Boundary trail", "Zigzag Trail"), list.map { it.other.name })
        assertEquals(0.0, list[0].nearestMiles!!, 0.05)
        assertEquals(11.0, list[1].nearestMiles!!, 0.2)
    }

    @Test
    fun withoutAReferencePointTheListIsAlphabeticalAndHasNoDistances() {
        val list = ConnectionList.build(own, links, reference = null)
        assertEquals(listOf("Alder Trail", "Boundary trail", "Middle Trail", "Zigzag Trail"), list.map { it.other.name })
        assertTrue(list.all { it.nearestMiles == null })
    }

    @Test
    fun roadsAreLeftOutUnlessAskedFor() {
        assertFalse(ConnectionList.build(own, links, here).any { it.other.uid == road.uid })
        assertTrue(ConnectionList.build(own, links, here, includeRoads = true).any { it.other.uid == road.uid })
    }

    @Test
    fun trailsThatRunTogetherAreFlagged() {
        val list = ConnectionList.build(own, links, here)
        assertTrue(list.first { it.other.uid == together.uid }.runsTogether)
        assertFalse(list.first { it.other.uid == near.uid }.runsTogether)
    }

    @Test
    fun aDifferentSpellingOfTheSameNameIsFlagged() {
        val list = ConnectionList.build(own, links, here)
        assertTrue(list.first { it.other.uid == variant.uid }.sameName)
        assertFalse(list.first { it.other.uid == near.uid }.sameName)
    }

    @Test
    fun aTrailThatMeetsNothingHasAnEmptyList() {
        assertTrue(ConnectionList.build(own, emptyList(), here).isEmpty())
        assertNull(ConnectionList.build(own, links, null).firstOrNull()?.nearestMiles)
    }

    @Test
    fun aConnectionRemembersTheJunctionToOpenItsPageAround() {
        val withReference = ConnectionList.build(own, links, here).first { it.other.uid == near.uid }
        assertEquals(45.000, withReference.anchor!!.lat, 1e-9) // Alder meets twice; the closer one to the reference
        val without = ConnectionList.build(own, links, reference = null).first { it.other.uid == near.uid }
        assertEquals(45.000, without.anchor!!.lat, 1e-9) // no reference: the first junction
        val farConnection = ConnectionList.build(own, links, here).first { it.other.uid == this.far.uid }
        assertEquals(45.58, farConnection.anchor!!.lat, 1e-9)
    }
}
