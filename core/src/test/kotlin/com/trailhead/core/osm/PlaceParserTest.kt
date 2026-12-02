package com.trailhead.core.osm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceParserTest {
    @Test
    fun readsNameDetailAndPosition() {
        val places = PlaceParser.parse(
            """[{"place_id":1,"lat":"45.5872","lon":"-122.3995","name":"Camas",
                 "display_name":"Camas, Clark County, Washington, United States","type":"city"}]"""
        )
        assertEquals(1, places.size)
        assertEquals("Camas", places[0].name)
        assertEquals("Camas, Clark County, Washington, United States", places[0].detail)
        assertEquals(45.5872, places[0].lat, 0.00001)
        assertEquals(-122.3995, places[0].lon, 0.00001)
    }

    @Test
    fun withoutANameTheFirstPartOfTheAddressIsUsed() {
        val places = PlaceParser.parse("""[{"lat":"45.0","lon":"-122.0","name":"","display_name":"12 Main Street, Springfield, USA"}]""")
        assertEquals("12 Main Street", places.single().name)
    }

    @Test
    fun aBareHouseNumberIsJoinedToTheStreet() {
        val places = PlaceParser.parse(
            """[{"lat":"45.6","lon":"-122.5","name":"","display_name":"7317, Northeast 20th Avenue, Vancouver, Washington, United States"}]"""
        )
        assertEquals("7317 Northeast 20th Avenue", places.single().name)
    }

    @Test
    fun impossibleOrIncompleteEntriesAreSkipped() {
        val places = PlaceParser.parse(
            """[{"lat":"95.0","lon":"0","display_name":"Nowhere"},
                {"lat":"abc","lon":"1","display_name":"Broken"},
                {"lon":"1","display_name":"No latitude"},
                {"lat":"1.5","lon":"2.5","display_name":"Fine, Place"}]"""
        )
        assertEquals(listOf("Fine"), places.map { it.name })
    }

    @Test
    fun anUnexpectedReplyGivesNothing() {
        assertTrue(PlaceParser.parse("""{"error":"rate limited"}""").isEmpty())
        assertTrue(PlaceParser.parse("[]").isEmpty())
    }
}
