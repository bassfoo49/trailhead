package com.trailhead.core.osm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverpassParserTest {
    private val nearbyReply = """
    {"version":0.6,"elements":[
      {"type":"relation","id":1,"center":{"lat":45.52,"lon":-122.72},
       "tags":{"name":"Wildwood Trail","route":"hiking","ref":"WW","network":"lwn","distance":"30.2 mi"}},
      {"type":"way","id":10,"center":{"lat":45.50,"lon":-122.70},"tags":{"name":"Wildwood Trail","highway":"path"}},
      {"type":"way","id":11,"center":{"lat":45.5101,"lon":-122.7101},"tags":{"name":"Leif Erikson Drive","highway":"track"}},
      {"type":"way","id":12,"center":{"lat":45.5102,"lon":-122.7102},"tags":{"name":"Leif Erikson Drive","highway":"track"}},
      {"type":"way","id":13,"center":{"lat":45.5,"lon":-122.7},"tags":{"highway":"path"}},
      {"type":"way","id":14,"center":{"lat":45.5,"lon":-122.7},"tags":{"name":"Main Street","highway":"footway","footway":"sidewalk"}}
    ]}"""

    private val origin = 45.51 to -122.71

    @Test
    fun severalPiecesOfAPathBecomeOneTrail() {
        val trails = OverpassParser.parseTrails(nearbyReply, origin.first, origin.second)
        val leif = trails.single { it.name == "Leif Erikson Drive" }
        assertEquals(OsmTrailKind.PATH, leif.kind)
        assertEquals(2, leif.segments)
        assertEquals(listOf(11L, 12L), leif.wayIds)
    }

    @Test
    fun aPathThatIsAlsoANamedRouteShowsOnlyAsTheRoute() {
        val trails = OverpassParser.parseTrails(nearbyReply, origin.first, origin.second)
        val wildwood = trails.filter { it.name == "Wildwood Trail" }
        assertEquals(1, wildwood.size)
        assertEquals(OsmTrailKind.ROUTE, wildwood[0].kind)
    }

    @Test
    fun unnamedWaysAndPavementsAreLeftOut() {
        val names = OverpassParser.parseTrails(nearbyReply, origin.first, origin.second).map { it.name }
        assertEquals(setOf("Wildwood Trail", "Leif Erikson Drive"), names.toSet())
    }

    @Test
    fun routeDetailsAreReadFromItsTags() {
        val route = OverpassParser.parseTrails(nearbyReply, origin.first, origin.second).single { it.kind == OsmTrailKind.ROUTE }
        assertEquals("WW", route.ref)
        assertEquals("Local", route.network)
        assertEquals(48.6, route.lengthKm!!, 0.1)
        assertEquals("r1", route.key)
    }

    @Test
    fun withoutAQueryTheNearestComeFirst() {
        val trails = OverpassParser.parseTrails(nearbyReply, origin.first, origin.second)
        assertEquals("Leif Erikson Drive", trails.first().name)
        assertTrue(trails.zipWithNext().all { (a, b) -> a.distanceFromOriginM <= b.distanceFromOriginM })
    }

    @Test
    fun withAQueryTheBestNameMatchesComeFirst() {
        val reply = """{"elements":[
          {"type":"way","id":1,"center":{"lat":45.0,"lon":-122.0},"tags":{"name":"Mount Wildcat Loop","highway":"path"}},
          {"type":"way","id":2,"center":{"lat":45.2,"lon":-122.0},"tags":{"name":"Wild Trail","highway":"path"}},
          {"type":"way","id":3,"center":{"lat":45.4,"lon":-122.0},"tags":{"name":"Wild","highway":"path"}},
          {"type":"relation","id":4,"center":{"lat":45.6,"lon":-122.0},"tags":{"name":"Wilderness Way","route":"hiking"}}
        ]}"""
        val names = OverpassParser.parseTrails(reply, 45.0, -122.0, query = "wild").map { it.name }
        // Exact match first; of two equal starts-with matches the named route beats the path; word matches last.
        assertEquals(listOf("Wild", "Wilderness Way", "Wild Trail", "Mount Wildcat Loop"), names)
    }

    @Test
    fun namesContainingMoreOfTheTypedWordsRankHigher() {
        val reply = """{"elements":[
          {"type":"way","id":1,"center":{"lat":45.600,"lon":-122.4},"tags":{"name":"Lacamas Heritage Trail","highway":"path"}},
          {"type":"way","id":2,"center":{"lat":45.640,"lon":-122.4},"tags":{"name":"Lacamas Lake Loop","highway":"path"}},
          {"type":"way","id":3,"center":{"lat":45.700,"lon":-122.4},"tags":{"name":"Round Lake Trail","highway":"path"}}
        ]}"""
        val names = OverpassParser.parseTrails(reply, 45.6, -122.4, query = "Lacamas Lake trail").map { it.name }
        // Two words matched first; of the one-word matches, the nearer comes first.
        assertEquals(listOf("Lacamas Lake Loop", "Lacamas Heritage Trail", "Round Lake Trail"), names)
    }

    @Test
    fun lengthTagsUnderstandUnits() {
        assertEquals(12.5, OverpassParser.parseLengthKm("12.5")!!, 0.001)
        assertEquals(12.5, OverpassParser.parseLengthKm("12,5 km")!!, 0.001)
        assertEquals(16.09, OverpassParser.parseLengthKm("10 mi")!!, 0.01)
        assertEquals(0.8, OverpassParser.parseLengthKm("800 m")!!, 0.001)
        assertNull(OverpassParser.parseLengthKm("long"))
        assertNull(OverpassParser.parseLengthKm(null))
    }

    @Test
    fun routeGeometryComesFromItsWayMembersAndSkipsTheRest() {
        val reply = """{"elements":[{"type":"relation","id":1,"members":[
          {"type":"way","ref":1,"role":"","geometry":[{"lat":45.0,"lon":-122.0},{"lat":45.001,"lon":-122.0}]},
          {"type":"node","ref":5,"role":"guidepost","lat":45.0,"lon":-122.0},
          {"type":"relation","ref":9,"role":""},
          {"type":"way","ref":2,"role":"","geometry":[{"lat":45.001,"lon":-122.0},{"lat":45.002,"lon":-122.0}]},
          {"type":"way","ref":3,"role":"","geometry":[{"lat":45.0}]}
        ]}]}"""
        val geometry = OverpassParser.parseGeometry(reply)
        assertEquals(2, geometry.segments.size)
        assertEquals(45.002, geometry.segments[1][1].lat, 0.000001)
    }

    @Test
    fun waysCanBeReadDirectly() {
        val reply = """{"elements":[{"type":"way","id":7,"geometry":[{"lat":1.0,"lon":2.0},{"lat":1.1,"lon":2.1}]}]}"""
        assertEquals(1, OverpassParser.parseGeometry(reply).segments.size)
    }

    @Test
    fun theServiceTimingOutIsRecognised() {
        val timedOut = """{"elements":[],"remark":"runtime error: Query timed out in \"query\" at line 4 after 26 seconds."}"""
        assertNotNull(OverpassParser.errorRemark(timedOut))
        assertNull(OverpassParser.errorRemark(nearbyReply))
        assertNull(OverpassParser.errorRemark("not json at all"))
    }
}
