package com.trailhead.core.catalog

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailClassifierTest {
    @Test
    fun realHikingTrailsAreKept() {
        listOf(
            "Dog Mountain Trail" to "path", "Mailbox Peak Trail" to "footway", "Lake Serene Trail" to "footway",
            "Lacamas Heritage Trail" to "path", "Pacific Crest Trail" to "bridleway",
            "Lewis & Clark Discovery Greenway Trail" to "path", "Rattlesnake Ledge Trail" to "footway",
            "Trail 123" to "track", "Kay's Loop" to "track", "Nordrum Lookout Trail" to "footway",
            "Rim Drive Trail" to "path", "Heritage Loop" to "footway", "Hill Climb" to "track",
            "Skyline Trail" to "footway", "High Bridge Trail #293" to "path",
        ).forEach { (name, fclass) -> assertTrue("$name should be a hiking trail", TrailClassifier.isHiking(name, fclass)) }
    }

    @Test
    fun forestRoadsAndStreetsAreHidden() {
        listOf(
            "South Dover Road" to "track", "National Forest Development Road 1601" to "track",
            "Forest Road 4400-035" to "track", "Whiskey Creek Road" to "track", "Balch Street" to "track",
            "East Highland Drive" to "track", "130th Avenue Northeast" to "footway",
            "Rattlesnake Road Southeast" to "footway", "Bureau of Indian Affairs Road 79" to "track",
        ).forEach { (name, fclass) -> assertFalse("$name should be hidden", TrailClassifier.isHiking(name, fclass)) }
    }

    @Test
    fun roadCodesAreHidden() {
        listOf("92-9", "BPA-2722", "30370", "C-9110").forEach {
            assertFalse("$it should be hidden", TrailClassifier.isHiking(it, "track"))
        }
    }

    @Test
    fun cityWalkwaysAreHidden() {
        listOf("Harbor Steps", "Pioneer Square Station Mezzanine", "Marion Street Pedestrian Bridge", "Paul Pigott Memorial Corridor")
            .forEach { assertFalse("$it should be hidden", TrailClassifier.isHiking(it, "footway")) }
    }

    @Test
    fun aTrailWordRescuesAnOtherwiseRoadLikeName() {
        assertTrue(TrailClassifier.isHiking("Old Mill Road Trail", "path"))
        assertTrue(TrailClassifier.isHiking("Burnt Bridge Creek Trail", "path"))
    }

    @Test
    fun untrailLikeTracksAreHiddenButScenicOnesStay() {
        assertFalse(TrailClassifier.isHiking("Hanley Curry", "track"))
        assertTrue(TrailClassifier.isHiking("Lake Point", "track"))
    }

    @Test
    fun junkNamesAreRecognised() {
        listOf("'", "-", "", " ", "a").forEach { assertTrue("[$it] is junk", TrailClassifier.isJunk(it)) }
        assertFalse(TrailClassifier.isJunk("Olé"))
    }
}
