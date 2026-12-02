package com.trailhead.core.gpx

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.time.OffsetDateTime
import javax.xml.parsers.SAXParserFactory

data class GpxPoint(val lat: Double, val lon: Double, val ele: Double? = null, val timeMs: Long? = null)

data class GpxWaypoint(val lat: Double, val lon: Double, val ele: Double?, val name: String)

/** What a GPX file contains: its name, the line to follow (track, or route if there is no track) and named places. */
data class GpxData(val name: String?, val points: List<GpxPoint>, val waypoints: List<GpxWaypoint>)

/** Reads GPX 1.0 and 1.1. Points with impossible coordinates are skipped. Throws if the file is not XML. */
object GpxParser {
    fun parse(input: InputStream): GpxData {
        val factory = SAXParserFactory.newInstance()
        factory.isNamespaceAware = false
        // A GPX file never needs a DOCTYPE or external entities; refuse them where the parser allows it.
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        val handler = Handler()
        factory.newSAXParser().parse(input, handler)
        return handler.result()
    }

    private class Handler : DefaultHandler() {
        private val stack = ArrayDeque<String>()
        private val text = StringBuilder()

        private val trackPoints = mutableListOf<GpxPoint>()
        private val routePoints = mutableListOf<GpxPoint>()
        private val waypoints = mutableListOf<GpxWaypoint>()

        private var metadataName: String? = null
        private var trackName: String? = null
        private var routeName: String? = null

        // The point or waypoint being read.
        private var kind: String? = null // "trkpt", "rtept" or "wpt"
        private var lat = Double.NaN
        private var lon = Double.NaN
        private var ele: Double? = null
        private var timeMs: Long? = null
        private var pointName: String? = null

        override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
            val name = local(qName)
            stack.addLast(name)
            text.setLength(0)
            if (name == "trkpt" || name == "rtept" || name == "wpt") {
                kind = name
                lat = attributes.getValue("lat")?.trim()?.toDoubleOrNull() ?: Double.NaN
                lon = attributes.getValue("lon")?.trim()?.toDoubleOrNull() ?: Double.NaN
                ele = null
                timeMs = null
                pointName = null
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            text.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            val name = local(qName)
            if (stack.isNotEmpty()) stack.removeLast()
            val parent = stack.lastOrNull()
            val value = text.toString().trim()

            when (name) {
                "ele" -> if (kind != null) ele = value.toDoubleOrNull()?.takeIf { it.isFinite() }
                "time" -> if (kind == "trkpt" || kind == "rtept") timeMs = parseTime(value)
                "name" -> when (parent) {
                    "wpt" -> pointName = value
                    "trk" -> if (trackName == null && value.isNotEmpty()) trackName = value
                    "rte" -> if (routeName == null && value.isNotEmpty()) routeName = value
                    "metadata" -> if (metadataName == null && value.isNotEmpty()) metadataName = value
                }
                "trkpt" -> finishPoint(trackPoints)
                "rtept" -> finishPoint(routePoints)
                "wpt" -> {
                    if (validCoordinates()) waypoints += GpxWaypoint(lat, lon, ele, pointName.orEmpty().ifBlank { "Waypoint" })
                    kind = null
                }
            }
            text.setLength(0)
        }

        private fun finishPoint(into: MutableList<GpxPoint>) {
            if (validCoordinates()) into += GpxPoint(lat, lon, ele, timeMs)
            kind = null
        }

        private fun validCoordinates() = lat in -90.0..90.0 && lon in -180.0..180.0

        private fun local(qName: String) = qName.substringAfter(':')

        private fun parseTime(value: String): Long? =
            runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()

        fun result() = GpxData(
            name = trackName ?: routeName ?: metadataName,
            points = if (trackPoints.isNotEmpty()) trackPoints.toList() else routePoints.toList(),
            waypoints = waypoints.toList(),
        )
    }
}
