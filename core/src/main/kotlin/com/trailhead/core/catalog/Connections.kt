package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint

/** One trail that this trail connects to, with everything the Connects To list shows about it. */
data class Connection(
    val other: TrailRecord,
    /** How many separate places the two trails meet (most pairs meet once). */
    val places: Int,
    /** Miles from the reference point to the closest of those places; null when no reference point is known. */
    val nearestMiles: Double?,
    /** True if the two trails run together for a stretch rather than crossing at a point. */
    val runsTogether: Boolean,
    /** True if the other trail has the same name apart from capitalisation or punctuation ("Boundary trail"). */
    val sameName: Boolean,
    /** The junction a page for this trail should be centred on: the one nearest the reference point, else the first. */
    val anchor: GeoPoint? = null,
)

/** Turns the raw junction rows of one trail into the list the trail page shows. */
object ConnectionList {
    /** Shared points at or above this many in one place mean the trails run together. */
    const val RUN_TOGETHER_POINTS = 5

    /**
     * Each connecting trail once, however many places they meet. Nearest first when a [reference] point is known (the
     * place searched from, or the phone), otherwise alphabetical. A long trail's own search point is meaningless, so it
     * is never used as the reference. Roads and streets are left out unless [includeRoads].
     */
    fun build(
        trail: TrailRecord,
        links: List<TrailLink>,
        reference: GeoPoint?,
        includeRoads: Boolean = false,
    ): List<Connection> {
        val own = SearchText.normalize(trail.name)
        val connections = links
            .filter { includeRoads || it.other.hiking }
            .groupBy { it.other.uid }
            .values
            .map { group ->
                val other = group.first().other
                Connection(
                    other = other,
                    places = group.size,
                    nearestMiles = reference?.let { ref -> group.minOf { GeoSearch.milesBetween(ref.lat, ref.lon, it.lat, it.lon) } },
                    runsTogether = group.any { it.shared >= RUN_TOGETHER_POINTS },
                    sameName = SearchText.normalize(other.name) == own,
                    anchor = (reference?.let { ref -> group.minByOrNull { GeoSearch.milesBetween(ref.lat, ref.lon, it.lat, it.lon) } } ?: group.first())
                        .let { GeoPoint(it.lat, it.lon) },
                )
            }
        val byName = compareBy<Connection> { it.other.name.lowercase() }
        return if (reference == null) connections.sortedWith(byName)
        else connections.sortedWith(compareBy<Connection> { it.nearestMiles ?: Double.MAX_VALUE }.then(byName))
    }
}
