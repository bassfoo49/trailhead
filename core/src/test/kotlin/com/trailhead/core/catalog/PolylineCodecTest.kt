package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PolylineCodecTest {
    // The example from Google's documentation of the format.
    private val example = listOf(GeoPoint(38.5, -120.2), GeoPoint(40.7, -120.95), GeoPoint(43.252, -126.453))
    private val encodedExample = "_p~iF~ps|U_ulLnnqC_mqNvxq`@"

    @Test
    fun encodesTheDocumentedExample() {
        assertEquals(encodedExample, PolylineCodec.encode(example))
    }

    @Test
    fun decodesTheDocumentedExample() {
        val points = PolylineCodec.decode(encodedExample)
        assertEquals(3, points.size)
        example.zip(points).forEach { (a, b) ->
            assertEquals(a.lat, b.lat, 1e-5)
            assertEquals(a.lon, b.lon, 1e-5)
        }
    }

    @Test
    fun roundTripKeepsAboutAMetre() {
        val line = (0 until 500).map { GeoPoint(45.6 + it * 0.00037, -122.4 - it * 0.00051) }
        val back = PolylineCodec.decode(PolylineCodec.encode(line))
        assertEquals(line.size, back.size)
        line.zip(back).forEach { (a, b) ->
            assertTrue(Math.abs(a.lat - b.lat) < 1e-5 && Math.abs(a.lon - b.lon) < 1e-5)
        }
    }

    @Test
    fun emptyAndTruncatedInputAreSafe() {
        assertEquals("", PolylineCodec.encode(emptyList()))
        assertTrue(PolylineCodec.decode("").isEmpty())
        assertTrue(PolylineCodec.decode(encodedExample.take(3)).isEmpty()) // ends in the middle of a number
    }

    @Test
    fun theLineIsMuchSmallerThanTheCoordinatesWrittenOut() {
        val line = (0 until 500).map { GeoPoint(45.6 + it * 0.00037, -122.4 - it * 0.00051) }
        val asText = line.joinToString(";") { "${it.lat},${it.lon}" }
        assertTrue(PolylineCodec.encode(line).length * 3 < asText.length)
    }

    @Test
    fun severalLinesShareOneTextWithSpacesBetweenThem() {
        val a = listOf(GeoPoint(45.7, -121.7), GeoPoint(45.701, -121.702), GeoPoint(45.703, -121.701))
        val b = listOf(GeoPoint(45.8, -121.9), GeoPoint(45.81, -121.91))
        val text = PolylineCodec.encodeParts(listOf(a, b))
        assertEquals(1, text.count { it == ' ' })
        val back = PolylineCodec.decodeParts(text)
        assertEquals(listOf(3, 2), back.map { it.size })
        assertEquals(45.703, back[0][2].lat, 1e-5)
        assertEquals(-121.91, back[1][1].lon, 1e-5)
    }

    @Test
    fun anEncodedLineNeverContainsASpaceOrAComma() {
        val text = PolylineCodec.encode((0 until 300).map { GeoPoint(45.0 + it * 0.0007, -122.0 - it * 0.0011) })
        assertTrue(text.none { it == ' ' || it == ',' || it == '"' || it == '\n' })
        assertTrue(text.all { it in '?'..'~' })
    }

    @Test
    fun piecesWithTooFewPointsAreDroppedWhenDecodingParts() {
        val one = PolylineCodec.encode(listOf(GeoPoint(45.0, -122.0)))
        val two = PolylineCodec.encode(listOf(GeoPoint(45.0, -122.0), GeoPoint(45.001, -122.001)))
        assertEquals(1, PolylineCodec.decodeParts("$one $two").size)
        assertTrue(PolylineCodec.decodeParts("").isEmpty())
        assertTrue(PolylineCodec.decodeParts("   ").isEmpty())
    }
}
