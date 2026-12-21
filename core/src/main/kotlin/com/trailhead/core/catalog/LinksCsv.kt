package com.trailhead.core.catalog

import java.io.Reader

/** One place where two trails meet, as stored in the links file. [trailA] is always the smaller id. */
class LinkRow(
    val trailA: String,
    val trailB: String,
    val kind: String,
    val lat: Double,
    val lon: Double,
    /** How many shared points make up this place; a large number means the two trails run together for a stretch. */
    val shared: Int,
)

/**
 * Reads `<state>-hiking-links-<version>.csv`, made by tools/prepare_trail_geometry.py from the same export as the
 * catalog and the lines. Two trails are linked where they share a point, which is how OpenStreetMap joins ways.
 * (The `kind` column is "junction" today; near misses and name families are possible later and are informational only.)
 *
 * Columns: trail_a, trail_b, lat, lon (required); kind, shared (optional).
 */
object LinksCsv {
    fun rows(reader: Reader): Sequence<LinkRow> = sequence {
        val input = CsvParser.rows(reader).iterator()
        require(input.hasNext()) { "The links file is empty" }
        val header = input.next().mapIndexed { index, title -> title.trim().lowercase() to index }.toMap()
        for (needed in listOf("trail_a", "trail_b", "lat", "lon")) {
            require(needed in header) { "The links file has no \"$needed\" column" }
        }
        while (input.hasNext()) {
            val fields = input.next()
            fun field(column: String): String = header[column]?.let { fields.getOrNull(it) }?.trim().orEmpty()

            val a = field("trail_a")
            val b = field("trail_b")
            val lat = field("lat").toDoubleOrNull()
            val lon = field("lon").toDoubleOrNull()
            if (a.isEmpty() || b.isEmpty() || a == b || lat == null || lon == null) continue
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
            yield(
                LinkRow(
                    a, b, field("kind").ifEmpty { "junction" }, lat, lon,
                    field("shared").toIntOrNull()?.coerceAtLeast(1) ?: 1,
                )
            )
        }
    }
}
