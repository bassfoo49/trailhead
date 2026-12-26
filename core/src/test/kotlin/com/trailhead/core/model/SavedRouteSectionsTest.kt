package com.trailhead.core.model

import com.trailhead.core.geo.TrackMath
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedRouteSectionsTest {
    // Two short sections a long way apart.
    private val points = listOf(
        RoutePoint(45.000, -122.0, 100.0), RoutePoint(45.001, -122.0, 100.0),
        RoutePoint(46.000, -122.0, 900.0), RoutePoint(46.001, -122.0, 900.0),
    )
    private val route = SavedRoute(
        id = "r", name = "n", importedAtMs = 0, points = points,
        distanceM = 0.0, elevationGainM = 0.0, elevationLossM = 0.0, sectionStarts = listOf(2),
    )

    @Test fun splitsAtBreaks() = assertEquals(listOf(points.take(2), points.drop(2)), route.sections())

    @Test fun noBreaksIsOneSection() = assertEquals(listOf(points), route.copy(sectionStarts = emptyList()).sections())

    @Test fun badBreaksAreIgnored() =
        assertEquals(route.sections(), route.copy(sectionStarts = listOf(9, 2, 0, -1, 2, 4)).sections())

    @Test fun gapAddsNoDistanceAndIsNotSmoothedOver() {
        val track = route.toTrackPoints()
        assertEquals(222.4, TrackMath.cumulativeDistancesM(track, route.sectionStarts).last(), 1.0)
        val profile = TrackMath.elevationProfile(track, sectionStarts = route.sectionStarts)
        assertEquals(listOf(100.0, 100.0, 900.0, 900.0), profile.map { it.altitudeM })
        assertTrue(profile.last().distanceM < 300.0)
    }

    @Test fun routeSavedBeforeThisChangeStillLoads() {
        val old = """{"id":"r","name":"n","importedAtMs":0,"points":[{"lat":45.0,"lon":-122.0}],""" +
            """"distanceM":0.0,"elevationGainM":0.0,"elevationLossM":0.0}"""
        val loaded = Json.decodeFromString<SavedRoute>(old)
        assertTrue(loaded.sectionStarts.isEmpty() && loaded.segments.isEmpty())
    }

    @Test fun provenanceSurvivesSaving() {
        val ref = SegmentRef("v1", "s1", 1, 2, 3, enterM = 50.0, exitM = 0.0, accessStatus = "unknown")
        val saved = route.copy(segments = listOf(ref))
        assertEquals(saved, Json.decodeFromString<SavedRoute>(Json.encodeToString(saved)))
    }
}
