package com.trailhead.core.elevation

import com.trailhead.core.geo.GeoPoint
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import java.util.Locale

/**
 * Terrain heights from the Open-Meteo elevation service (a 90 metre Copernicus model: fine for the shape of a
 * climb, rough for its exact size). Data credit to Copernicus and Open-Meteo is required wherever it is used.
 */
object OpenMeteoElevation {
    const val MAX_POINTS_PER_REQUEST = 100

    fun url(points: List<GeoPoint>): String {
        require(points.size in 1..MAX_POINTS_PER_REQUEST) { "1 to $MAX_POINTS_PER_REQUEST points per request" }
        val lats = points.joinToString(",") { String.format(Locale.US, "%.5f", it.lat) }
        val lons = points.joinToString(",") { String.format(Locale.US, "%.5f", it.lon) }
        return "https://api.open-meteo.com/v1/elevation?latitude=$lats&longitude=$lons"
    }

    /** One height per requested point, in order; null where the service has none. */
    fun parse(text: String): List<Double?> {
        val array = Json.parseToJsonElement(text).jsonObject["elevation"] as? JsonArray ?: return emptyList()
        return array.map { (it as? JsonPrimitive)?.doubleOrNull?.takeIf { v -> v.isFinite() } }
    }

    /** Fills gaps with the nearest known neighbour; null if nothing at all is known. */
    fun fillGaps(values: List<Double?>): List<Double>? {
        if (values.none { it != null }) return null
        val out = DoubleArray(values.size)
        var last: Double? = values.firstOrNull { it != null }
        for (i in values.indices) {
            val v = values[i]
            if (v != null) last = v
            out[i] = last ?: 0.0
        }
        return out.toList()
    }
}
