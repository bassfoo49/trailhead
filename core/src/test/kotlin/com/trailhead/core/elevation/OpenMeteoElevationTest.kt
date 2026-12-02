package com.trailhead.core.elevation

import com.trailhead.core.geo.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenMeteoElevationTest {
    @Test
    fun urlListsLatitudesThenLongitudes() {
        val url = OpenMeteoElevation.url(listOf(GeoPoint(45.5152, -122.6784), GeoPoint(45.6, -122.5)))
        assertEquals(
            "https://api.open-meteo.com/v1/elevation?latitude=45.51520,45.60000&longitude=-122.67840,-122.50000",
            url,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun moreThanTheLimitIsRefused() {
        OpenMeteoElevation.url(List(101) { GeoPoint(45.0, -122.0) })
    }

    @Test
    fun replyIsReadInOrderWithGapsAsNull() {
        val values = OpenMeteoElevation.parse("""{"elevation":[38.0,null,120.5]}""")
        assertEquals(listOf(38.0, null, 120.5), values)
    }

    @Test
    fun anUnexpectedReplyGivesNothing() {
        assertTrue(OpenMeteoElevation.parse("""{"reason":"Too many requests","error":true}""").isEmpty())
    }

    @Test
    fun gapsAreFilledFromNeighbours() {
        assertEquals(listOf(10.0, 10.0, 12.0, 12.0), OpenMeteoElevation.fillGaps(listOf(null, 10.0, 12.0, null)))
        assertNull(OpenMeteoElevation.fillGaps(listOf(null, null)))
    }
}
