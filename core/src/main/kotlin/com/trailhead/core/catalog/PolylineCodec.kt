package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint

/**
 * Google's encoded polyline format at 5 decimal places (about a metre): a trail's line as a short piece of text,
 * roughly a quarter of the size of the coordinates written out.
 */
object PolylineCodec {
    private const val SCALE = 1e5

    fun encode(points: List<GeoPoint>): String {
        val out = StringBuilder()
        var lastLat = 0
        var lastLon = 0
        for (p in points) {
            val lat = Math.round(p.lat * SCALE).toInt()
            val lon = Math.round(p.lon * SCALE).toInt()
            writeValue(lat - lastLat, out)
            writeValue(lon - lastLon, out)
            lastLat = lat
            lastLon = lon
        }
        return out.toString()
    }

    fun decode(text: String): List<GeoPoint> {
        val points = ArrayList<GeoPoint>()
        var index = 0
        var lat = 0
        var lon = 0
        while (index < text.length) {
            val dLat = readValue(text, index) ?: break
            index = dLat.second
            val dLon = readValue(text, index) ?: break
            index = dLon.second
            lat += dLat.first
            lon += dLon.first
            points += GeoPoint(lat / SCALE, lon / SCALE)
        }
        return points
    }

    /**
     * Several lines in one text, separated by single spaces. A space can never occur inside an encoded line (those
     * use only the characters from "?" to "~"), so no escaping is needed and the text is safe in a CSV field.
     */
    fun encodeParts(parts: List<List<GeoPoint>>): String = parts.joinToString(" ") { encode(it) }

    /** The lines of [encodeParts]; pieces with fewer than two points are dropped. */
    fun decodeParts(text: String): List<List<GeoPoint>> =
        text.split(' ').filter { it.isNotEmpty() }.map { decode(it) }.filter { it.size >= 2 }

    private fun writeValue(value: Int, out: StringBuilder) {
        var v = if (value < 0) (value shl 1).inv() else value shl 1
        while (v >= 0x20) {
            out.append(((0x20 or (v and 0x1f)) + 63).toChar())
            v = v shr 5
        }
        out.append((v + 63).toChar())
    }

    /** The decoded number and the index just after it, or null if the text ends in the middle of a number. */
    private fun readValue(text: String, start: Int): Pair<Int, Int>? {
        var index = start
        var shift = 0
        var result = 0
        while (true) {
            if (index >= text.length) return null
            val b = text[index++].code - 63
            result = result or ((b and 0x1f) shl shift)
            shift += 5
            if (b < 0x20) break
        }
        val value = if (result and 1 != 0) (result shr 1).inv() else result shr 1
        return value to index
    }
}
