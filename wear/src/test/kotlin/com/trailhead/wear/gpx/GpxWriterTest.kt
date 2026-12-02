package com.trailhead.wear.gpx

import com.trailhead.core.gpx.GpxWriter
import com.trailhead.core.model.TrackPoint
import com.trailhead.core.model.Waypoint
import com.trailhead.core.model.WaypointType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

class GpxWriterTest {
    private val track = listOf(
        TrackPoint(timestampMs = 1_700_000_000_000L, latitude = 45.6312, longitude = -122.5310, altitudeGpsM = 85.0, heartRateBpm = 120),
        TrackPoint(timestampMs = 1_700_000_005_000L, latitude = 45.6313, longitude = -122.5311, altitudeBaroM = 90.5),
    )
    private val pins = listOf(
        Waypoint(id = "w1", timestampMs = 1_700_000_002_000L, latitude = 45.6312, longitude = -122.5310,
            altitudeM = 86.0, label = "Water & rest <spring>", type = WaypointType.WATER),
    )

    private fun parse(xml: String) =
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray()))

    @Test
    fun outputIsWellFormedXmlWithExpectedCounts() {
        val doc = parse(GpxWriter.write("Test hike", track, pins))
        assertEquals(2, doc.getElementsByTagName("trkpt").length)
        assertEquals(1, doc.getElementsByTagName("wpt").length)
        assertEquals("1.1", doc.documentElement.getAttribute("version"))
    }

    @Test
    fun coordinatesAreWrittenWithSixDecimals() {
        val xml = GpxWriter.write("t", track, emptyList())
        assertTrue(xml.contains("<trkpt lat=\"45.631200\" lon=\"-122.531000\">"))
    }

    @Test
    fun specialCharactersInNamesAreEscaped() {
        val xml = GpxWriter.write("A & B", track, pins)
        assertTrue(xml.contains("<name>A &amp; B</name>"))
        assertTrue(xml.contains("Water &amp; rest &lt;spring&gt;"))
        parse(xml) // still well-formed
    }

    @Test
    fun heartRateGoesInTheTrackPointExtension() {
        val xml = GpxWriter.write("t", track, emptyList())
        assertTrue(xml.contains("<gpxtpx:hr>120</gpxtpx:hr>"))
        assertEquals(1, Regex("<gpxtpx:hr>").findAll(xml).count()) // only the first point had heart rate
    }

    @Test
    fun elevationPrefersBarometricThenGps() {
        val doc = parse(GpxWriter.write("t", track, emptyList()))
        val points = doc.getElementsByTagName("trkpt")
        val firstEle = (points.item(0) as Element).getElementsByTagName("ele").item(0).textContent
        val secondEle = (points.item(1) as Element).getElementsByTagName("ele").item(0).textContent
        assertEquals("85.0", firstEle)
        assertEquals("90.5", secondEle)
    }

    @Test
    fun emptyTrackStillProducesValidGpx() {
        val doc = parse(GpxWriter.write("Empty", emptyList(), emptyList()))
        assertEquals(0, doc.getElementsByTagName("trkpt").length)
    }
}
