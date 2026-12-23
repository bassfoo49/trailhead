package com.trailhead.core.catalog

import java.util.Locale

/** What the Trail Detail Page says: its labels and the plain-English notes about long, scattered and disconnected trails. */
object TrailPage {
    /** From this length a trail is a "long trail": its length is the whole trail, not a hike. */
    const val LONG_TRAIL_MILES = 25.0

    /** Connections shown before "Show all". */
    const val CONNECTIONS_SHOWN = 5

    const val LENGTH_NOTE =
        "Trail network length is the combined length of every mapped piece that carries this name. It is not a hike distance."

    fun isLong(trail: TrailRecord): Boolean = trail.lengthMiles >= LONG_TRAIL_MILES

    fun lengthLabel(miles: Double): String = when {
        miles < 0.1 -> "under 0.1 mi"
        miles < 10.0 -> String.format(Locale.US, "%.1f mi", miles)
        else -> String.format(Locale.US, "%.0f mi", miles)
    }

    private fun milesLabel(miles: Double): String =
        if (miles >= 10.0) String.format(Locale.US, "%.0f miles", miles) else String.format(Locale.US, "%.1f miles", miles)

    /**
     * Notes shown under the facts, most important first. Long trails, scattered trails (several separate places) and
     * trails that meet nothing each get one; a trail can have several.
     */
    fun notes(trail: TrailRecord, geometry: TrailGeometry?, connectionCount: Int): List<String> {
        val notes = ArrayList<String>()
        val scattered = geometry != null && geometry.clusters > 1
        if (isLong(trail)) {
            notes += "Long trail. The length shown is for the whole trail, not for a hike; you would choose a section of it."
        }
        if (scattered) {
            val places = geometry!!.clusters
            val spread = milesLabel(geometry.spreadMiles)
            notes += if (isLong(trail)) {
                "Its mapped pieces form $places separate stretches, with gaps of up to $spread between them, so it is not one continuous line."
            } else {
                "This name is used in $places separate places, up to $spread apart. The view and the map show the area you came from, or else the one nearest you, when that is known."
            }
        }
        if (connectionCount == 0) {
            notes += "No mapped connections. It may start at a road, or have a gap in the map data."
        }
        if (!trail.hiking) {
            notes += "This looks like a road, street or city walkway rather than a hiking trail."
        }
        if (geometry == null) {
            notes += "The catalog has no lines for this trail yet, so the map can only show where it is."
        }
        return notes
    }

    /** The second line of a Connects To row: size of the other trail, how near the junction is, and anything unusual. */
    fun connectionLine(connection: Connection): String = listOfNotNull(
        lengthLabel(connection.other.lengthMiles),
        connection.nearestMiles?.let { if (it < 0.1) "junction right here" else String.format(Locale.US, "junction %.1f mi away", it) },
        if (connection.places > 1) "meets in ${connection.places} places" else null,
        if (connection.runsTogether) "runs together" else null,
        if (connection.sameName) "same name, different spelling" else null,
    ).joinToString("  \u00B7  ")

    /** Says how the Connects To list is ordered. [referenceName] is "your location" or the place that was searched, or null. */
    fun orderCaption(referenceName: String?): String =
        if (referenceName != null) "Nearest first, measured from $referenceName." else "Alphabetical: there is no place to measure from."
}
