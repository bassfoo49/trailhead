package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.MapArea
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** The three questions the context builder asks of the catalog. Nothing here needs a map, only the stored data. */
interface TrailContextSource {
    /** Trails whose stored area (the box around their main cluster) overlaps [window]. */
    suspend fun trailsInBox(window: MapArea, includeRoads: Boolean): List<TrailRecord>

    /** Every place where this trail meets another one. */
    suspend fun links(uid: String): List<TrailLink>

    /** The lines of these trails, one list of points per separate piece. Trails without lines are left out. */
    suspend fun geometries(uids: Collection<String>): Map<String, List<List<GeoPoint>>>
}

/** How a trail relates to the page trail in a context view. A trail has exactly one role per view. */
enum class ContextRole {
    /** The trail the page describes. */
    SELECTED,

    /** Shares a mapped junction with the page trail. */
    DIRECT,

    /** Shares a junction with a direct trail, but not with the page trail. */
    SECOND_RING,

    /** Passes through the view; no mapped junction with the page trail. */
    NEARBY,
}

/** One trail in the view. [lines] are already clipped to the window. */
data class ContextTrail(
    val trail: TrailRecord,
    val role: ContextRole,
    val lines: List<List<GeoPoint>>,
    /** For a second-ring trail: the direct trail it is connected through. */
    val via: TrailRecord?,
    /** Junction places shared with the page trail (direct) or with [via] (second ring); 0 otherwise. */
    val junctions: Int,
    /** Miles from the centre of the view to the nearest junction (direct, second ring) or to the nearest line (nearby). */
    val nearestMiles: Double,
    /** Where a page opened for this trail should be centred: the junction it shares with what it was reached from. */
    val anchor: GeoPoint,
)

data class ContextJunction(val point: GeoPoint, val withPage: Boolean)

/** Everything the context drawing and its legend need. */
data class TrailContext(
    val page: TrailRecord,
    val window: MapArea,
    /** The page trail first, then direct, second-ring and nearby trails, each group nearest-first. */
    val trails: List<ContextTrail>,
    val junctions: List<ContextJunction>,
    val moreSecondRing: Int,
    val moreNearby: Int,
    /** True when the window is built around a junction because the trail is too long or large to draw whole. */
    val anchored: Boolean,
    /** True for a long or large trail with nothing to anchor on: only the whole trail and its junctions are drawn. */
    val overview: Boolean,
    /** "Within two steps of the Pacific Crest Trail, through ...", or null. */
    val reach: String?,
    val marginMiles: Double,
) {
    val pageTrail: ContextTrail get() = trails.first { it.role == ContextRole.SELECTED }

    fun find(uid: String?): ContextTrail? = uid?.let { id -> trails.firstOrNull { it.trail.uid == id } }

    fun count(role: ContextRole): Int = trails.count { it.role == role }
}

/** The area drawn, and the rules for choosing it. */
object ContextWindow {
    /** The margin steps behind "Wider" and "Closer", in miles. */
    val MARGIN_STEPS = listOf(1.0, 2.0, 4.0)

    /** A trail bigger than this is drawn around an anchor point instead of whole. */
    const val LARGE_EXTENT_MILES = 10.0

    fun marginLabel(miles: Double): String = if (miles == 1.0) "1 mile" else "${miles.toInt()} miles"

    fun extentMiles(box: MapArea): Double = GeoSearch.milesBetween(box.south, box.west, box.north, box.east)

    /** Long trails (25 mi or more) and trails whose area is over 10 miles across have no useful size of their own. */
    fun needsAnchor(trail: TrailRecord, ownBox: MapArea): Boolean =
        TrailPage.isLong(trail) || extentMiles(ownBox) > LARGE_EXTENT_MILES

    fun boundsOf(parts: List<List<GeoPoint>>): MapArea? {
        var south = Double.MAX_VALUE
        var north = -Double.MAX_VALUE
        var west = Double.MAX_VALUE
        var east = -Double.MAX_VALUE
        var any = false
        for (part in parts) for (p in part) {
            any = true
            if (p.lat < south) south = p.lat
            if (p.lat > north) north = p.lat
            if (p.lon < west) west = p.lon
            if (p.lon > east) east = p.lon
        }
        return if (any) MapArea(south, west, north, east) else null
    }

    fun expand(box: MapArea, miles: Double): MapArea {
        val dLat = miles / GeoSearch.MILES_PER_DEGREE_LAT
        val dLon = miles / (69.172 * cos(Math.toRadians((box.south + box.north) / 2)).coerceAtLeast(0.01))
        return MapArea(box.south - dLat, box.west - dLon, box.north + dLat, box.east + dLon)
    }

    fun around(point: GeoPoint, miles: Double): MapArea = expand(MapArea(point.lat, point.lon, point.lat, point.lon), miles)

    fun centre(window: MapArea) = GeoPoint((window.south + window.north) / 2, (window.west + window.east) / 2)

    fun contains(window: MapArea, lat: Double, lon: Double): Boolean =
        lat in window.south..window.north && lon in window.west..window.east

    /**
     * The parts of [parts] that lie in [window]: every segment whose bounding box touches the window is kept (a long
     * straight segment with no point inside still crosses it), and runs of kept segments stay joined.
     */
    fun clip(parts: List<List<GeoPoint>>, window: MapArea): List<List<GeoPoint>> {
        val out = ArrayList<List<GeoPoint>>()
        for (part in parts) {
            var run = ArrayList<GeoPoint>()
            for (i in 0 until part.size - 1) {
                val a = part[i]
                val b = part[i + 1]
                val touches = max(a.lat, b.lat) >= window.south && min(a.lat, b.lat) <= window.north &&
                    max(a.lon, b.lon) >= window.west && min(a.lon, b.lon) <= window.east
                if (touches) {
                    if (run.isEmpty()) run.add(a)
                    run.add(b)
                } else {
                    if (run.size >= 2) out += run
                    run = ArrayList()
                }
            }
            if (run.size >= 2) out += run
        }
        return out
    }
}

object ContextAnchor {
    /** Of a trail's junctions, the one nearest [reference] (the place searched or the phone); null without a reference. */
    fun nearestJunction(links: List<TrailLink>, reference: GeoPoint?): GeoPoint? {
        if (reference == null) return null
        val nearest = links.minByOrNull { GeoSearch.milesBetween(reference.lat, reference.lon, it.lat, it.lon) } ?: return null
        return GeoPoint(nearest.lat, nearest.lon)
    }
}

/** The one-line summary of which long trails are within reach. */
object ReachLine {
    fun build(directLong: List<TrailRecord>, secondLong: List<Pair<TrailRecord, TrailRecord>>): String? {
        val sentences = ArrayList<String>()
        val direct = directLong.map { it.name }.distinct().sorted()
        if (direct.isNotEmpty()) {
            sentences += "Connects directly to " + list(direct) + "."
        }
        val second = secondLong.distinctBy { it.first.uid }.sortedBy { it.first.name }
        if (second.isNotEmpty()) {
            sentences += if (second.size == 1) {
                "Within two steps of ${second[0].first.name}, through ${second[0].second.name}."
            } else {
                "Within two steps of " + list(second.map { it.first.name }) + "."
            }
        }
        return sentences.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    private fun list(names: List<String>): String = when {
        names.size == 1 -> names[0]
        names.size == 2 -> "${names[0]} and ${names[1]}"
        else -> "${names[0]}, ${names[1]} and ${names.size - 2} more"
    }
}

/** What the focus card says about a trail in the view. */
object ContextText {
    fun relationship(t: ContextTrail): String = when (t.role) {
        ContextRole.SELECTED -> "This trail."
        ContextRole.DIRECT -> {
            val distance = nearLabel(t.nearestMiles)
            if (t.junctions <= 1) "Connected to this trail at one junction, $distance."
            else "Connected to this trail at ${t.junctions} junctions, the nearest $distance."
        }
        ContextRole.SECOND_RING ->
            "Connected through ${t.via?.name ?: "a connecting trail"}. No mapped junction with this trail."
        ContextRole.NEARBY -> "Nearby. No mapped junction with this trail."
    }

    /** For a connecting trail whose junction lies outside the current view. */
    const val OUTSIDE_VIEW = "Connected to this trail, but its junction is outside this view. Try Wider."

    private fun nearLabel(miles: Double) =
        if (miles < 0.05) "right at the centre of the view" else String.format(java.util.Locale.US, "%.1f mi from the centre of the view", miles)
}
