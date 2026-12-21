package com.trailhead.core.catalog

import com.trailhead.core.geo.MapArea
import java.io.Reader

/** One trail's lines as stored in the geometry file: encoded pieces separated by spaces, and the box to zoom to. */
class GeometryRow(
    val trailId: String,
    val polylines: String,
    val points: Int,
    val fit: MapArea?,
    val clusters: Int = 1,
    val spreadMiles: Double = 0.0,
)

/**
 * Reads `<state>-hiking-geometry-<version>.csv`, made by tools/prepare_trail_geometry.py from the same QGIS export
 * as the catalog (trail ids are renumbered by every export, so the two files only match as a pair).
 *
 * Columns: trail_id, polylines (required); points, fit_s, fit_w, fit_n, fit_e, clusters, spread_mi (optional).
 */
object GeometryCsv {
    /** Rows are produced lazily. A file without the needed columns throws [IllegalArgumentException] when read. */
    fun rows(reader: Reader): Sequence<GeometryRow> = sequence {
        val input = CsvParser.rows(reader).iterator()
        require(input.hasNext()) { "The geometry file is empty" }
        val header = input.next().mapIndexed { index, title -> title.trim().lowercase() to index }.toMap()
        for (needed in listOf("trail_id", "polylines")) {
            require(needed in header) { "The geometry file has no \"$needed\" column" }
        }
        while (input.hasNext()) {
            val fields = input.next()
            fun field(column: String): String = header[column]?.let { fields.getOrNull(it) }?.trim().orEmpty()

            val id = field("trail_id")
            val lines = field("polylines")
            if (id.isEmpty() || lines.isEmpty()) continue

            val south = field("fit_s").toDoubleOrNull()
            val west = field("fit_w").toDoubleOrNull()
            val north = field("fit_n").toDoubleOrNull()
            val east = field("fit_e").toDoubleOrNull()
            val fit = if (south != null && west != null && north != null && east != null && south <= north && west <= east) {
                MapArea(south, west, north, east)
            } else {
                null
            }
            yield(
                GeometryRow(
                    id, lines, field("points").toIntOrNull() ?: 0, fit,
                    clusters = field("clusters").toIntOrNull()?.coerceAtLeast(1) ?: 1,
                    spreadMiles = field("spread_mi").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                )
            )
        }
    }
}
