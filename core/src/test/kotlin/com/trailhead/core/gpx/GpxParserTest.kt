package com.trailhead.core.gpx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.Instant

class GpxParserTest {
    private fun parse(xml: String) = GpxParser.parse(ByteArrayInputStream(xml.toByteArray()))

    private val track = """<?xml version="1.0" encoding="UTF-8"?>
<gpx version="1.1" creator="test" xmlns="http://www.topografix.com/GPX/1/1"
     xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1">
  <metadata><name>Metadata name</name></metadata>
  <wpt lat="45.0005" lon="-122.0"><ele>50</ele><name>Spring &amp; creek</name></wpt>
  <trk><name>Wildwood Trail</name><trkseg>
    <trkpt lat="45.0000" lon="-122.0000"><ele>100.5</ele><time>2026-01-01T10:00:00Z</time>
      <extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>120</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions>
    </trkpt>
    <trkpt lat="45.0010" lon="-122.0000"><ele>110</ele></trkpt>
    <trkpt lat="91.0" lon="0"><ele>1</ele></trkpt>
    <trkpt lat="45.0020" lon="-122.0000"/>
  </trkseg></trk>
</gpx>"""

    @Test
    fun readsTrackNamePointsElevationAndTime() {
        val gpx = parse(track)
        assertEquals("Wildwood Trail", gpx.name) // the track's name wins over the file's metadata name
        assertEquals(3, gpx.points.size)         // the point at latitude 91 is skipped
        assertEquals(100.5, gpx.points[0].ele!!, 0.0001)
        assertEquals(Instant.parse("2026-01-01T10:00:00Z").toEpochMilli(), gpx.points[0].timeMs)
        assertNull(gpx.points[2].ele)
        assertEquals(45.0020, gpx.points[2].lat, 0.000001)
    }

    @Test
    fun readsWaypointsWithDecodedNames() {
        val gpx = parse(track)
        assertEquals(1, gpx.waypoints.size)
        assertEquals("Spring & creek", gpx.waypoints[0].name)
        assertEquals(50.0, gpx.waypoints[0].ele!!, 0.0001)
    }

    @Test
    fun usesTheRouteWhenThereIsNoTrack() {
        val gpx = parse(
            """<gpx version="1.1"><rte><name>Planned loop</name>
                 <rtept lat="1.0" lon="2.0"/><rtept lat="1.1" lon="2.1"/></rte></gpx>"""
        )
        assertEquals("Planned loop", gpx.name)
        assertEquals(2, gpx.points.size)
    }

    @Test
    fun fallsBackToTheMetadataName() {
        val gpx = parse("""<gpx><metadata><name>Only metadata</name></metadata><trk><trkseg><trkpt lat="1" lon="1"/></trkseg></trk></gpx>""")
        assertEquals("Only metadata", gpx.name)
    }

    @Test
    fun joinsAllSegmentsOfATrack() {
        val gpx = parse(
            """<gpx><trk><trkseg><trkpt lat="1" lon="1"/><trkpt lat="1.1" lon="1"/></trkseg>
                 <trkseg><trkpt lat="1.2" lon="1"/></trkseg></trk></gpx>"""
        )
        assertEquals(3, gpx.points.size)
    }

    @Test
    fun aFileWithOnlyWaypointsHasNoLine() {
        val gpx = parse("""<gpx><wpt lat="1" lon="1"><name>A</name></wpt></gpx>""")
        assertTrue(gpx.points.isEmpty())
        assertEquals(1, gpx.waypoints.size)
    }

    @Test
    fun timesWithOffsetsAreUnderstood() {
        val gpx = parse("""<gpx><trk><trkseg><trkpt lat="1" lon="1"><time>2026-01-01T12:00:00+02:00</time></trkpt></trkseg></trk></gpx>""")
        assertEquals(Instant.parse("2026-01-01T10:00:00Z").toEpochMilli(), gpx.points[0].timeMs)
    }

    @Test(expected = Exception::class)
    fun aFileThatIsNotXmlIsRejected() {
        parse("this is not a gpx file")
    }
}
