package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.MapArea

/**
 * One catalog name can be used in several places. These group a trail's pieces into those places (the same rule the
 * data script uses: pieces within a few hundred metres belong together) and pick the one the user is looking at.
 */
object TrailClusters {
    private const val CELL_DEGREES = 0.0025

    fun group(parts: List<List<GeoPoint>>): List<List<List<GeoPoint>>> {
        val parent = IntArray(parts.size) { it }
        fun find(start: Int): Int {
            var a = start
            while (parent[a] != a) {
                parent[a] = parent[parent[a]]
                a = parent[a]
            }
            return a
        }
        val grid = HashMap<Pair<Int, Int>, Int>()
        parts.forEachIndexed { index, part ->
            if (part.isEmpty()) return@forEachIndexed
            val step = maxOf(1, part.size / 60)
            val sample = part.filterIndexed { i, _ -> i % step == 0 } + part.last()
            for (p in sample) {
                val x = (p.lon / CELL_DEGREES).toInt()
                val y = (p.lat / CELL_DEGREES).toInt()
                for (dx in -1..1) for (dy in -1..1) grid[(x + dx) to (y + dy)]?.let { parent[find(index)] = find(it) }
                grid[x to y] = index
            }
        }
        return parts.indices.filter { parts[it].isNotEmpty() }.groupBy { find(it) }.values.map { ids -> ids.map { parts[it] } }
    }

    /** The area of the place nearest [focus]; null if there is no focus or the trail is all in one place. */
    fun areaNearest(parts: List<List<GeoPoint>>, focus: GeoPoint?): MapArea? {
        if (focus == null) return null
        val places = group(parts)
        if (places.size < 2) return null
        val nearest = places.minByOrNull { place ->
            place.minOf { part -> part.minOf { GeoSearch.milesBetween(focus.lat, focus.lon, it.lat, it.lon) } }
        } ?: return null
        return ContextWindow.boundsOf(nearest)
    }

    /** What "Show on map" should zoom to: the local place for a scattered trail, otherwise [stored]. Long trails keep [stored]. */
    fun mapFit(trail: TrailRecord, parts: List<List<GeoPoint>>, stored: MapArea?, focus: GeoPoint?): MapArea? {
        if (TrailPage.isLong(trail)) return stored
        // A little room around it: a very short place would otherwise zoom in absurdly far.
        return areaNearest(parts, focus)?.let { ContextWindow.expand(it, 0.15) } ?: stored
    }
}
