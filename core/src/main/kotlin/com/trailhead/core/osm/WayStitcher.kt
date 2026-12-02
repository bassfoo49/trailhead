package com.trailhead.core.osm

import com.trailhead.core.geo.GeoPoint
import kotlin.math.cos

/**
 * Joins a trail's pieces into one line. OpenStreetMap stores a trail as many separate ways, in any
 * direction. Starting from the first piece, the closest loose end is attached to either end of the line,
 * turned around if needed. Gaps are bridged with a straight line; side branches can make a route
 * zigzag, which is the cost of not having a proper trail graph.
 */
object WayStitcher {
    fun stitch(segments: List<List<GeoPoint>>): List<GeoPoint> {
        val parts = segments.filter { it.size >= 2 }.toMutableList()
        if (parts.isEmpty()) return emptyList()

        val cosLat = cos(Math.toRadians(parts[0][0].lat))
        fun d2(a: GeoPoint, b: GeoPoint): Double {
            val dx = (a.lon - b.lon) * 111_320.0 * cosLat
            val dy = (a.lat - b.lat) * 110_540.0
            return dx * dx + dy * dy
        }

        val chain = ArrayDeque(parts.removeAt(0))
        while (parts.isNotEmpty()) {
            val head = chain.first()
            val tail = chain.last()
            var bestIndex = 0
            var bestDistance = Double.MAX_VALUE
            var append = true
            var reverse = false

            fun consider(distance: Double, index: Int, atTail: Boolean, reversed: Boolean) {
                if (distance < bestDistance) {
                    bestDistance = distance
                    bestIndex = index
                    append = atTail
                    reverse = reversed
                }
            }
            for (i in parts.indices) {
                val first = parts[i].first()
                val last = parts[i].last()
                consider(d2(tail, first), i, atTail = true, reversed = false)
                consider(d2(tail, last), i, atTail = true, reversed = true)
                consider(d2(last, head), i, atTail = false, reversed = false)
                consider(d2(first, head), i, atTail = false, reversed = true)
            }

            val piece = parts.removeAt(bestIndex)
            val oriented = if (reverse) piece.asReversed() else piece
            if (append) {
                // Skip the shared point when the piece starts where the line ends.
                val skipFirst = d2(tail, oriented.first()) < 1.0
                oriented.forEachIndexed { k, p -> if (!(k == 0 && skipFirst)) chain.addLast(p) }
            } else {
                val dropLast = d2(oriented.last(), head) < 1.0
                val toAdd = if (dropLast) oriented.dropLast(1) else oriented
                for (p in toAdd.asReversed()) chain.addFirst(p)
            }
        }
        return chain.toList()
    }
}
