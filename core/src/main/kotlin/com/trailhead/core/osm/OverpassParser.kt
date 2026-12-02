package com.trailhead.core.osm

import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.TrackMath
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/** Reads Overpass JSON into trails and lines. */
object OverpassParser {
    private val json = Json { ignoreUnknownKeys = true }
    private const val MAX_RESULTS = 60

    /** The service's own complaint (for example a timeout), which arrives with an otherwise normal reply. */
    fun errorRemark(text: String): String? =
        runCatching { json.parseToJsonElement(text).jsonObject["remark"]?.let { (it as? JsonPrimitive)?.contentOrNull } }
            .getOrNull()
            ?.takeIf { it.contains("error", ignoreCase = true) || it.contains("timed out", ignoreCase = true) }

    /**
     * The trails in an `out tags center` reply. Several pieces of one path become one trail, and a path
     * that is also a named route is shown only as the route. With a [query], the best name matches come
     * first; otherwise the nearest do.
     */
    fun parseTrails(text: String, originLat: Double, originLon: Double, query: String? = null): List<OsmTrail> {
        val routes = mutableListOf<OsmTrail>()
        val pathGroups = LinkedHashMap<String, OsmTrail>()

        for (element in elements(text)) {
            val tags = tags(element)
            val name = tags["name"]?.trim().orEmpty()
            if (name.isEmpty()) continue
            val center = element["center"] as? JsonObject ?: continue
            val lat = center["lat"].asDouble() ?: continue
            val lon = center["lon"].asDouble() ?: continue
            val away = TrackMath.distanceM(originLat, originLon, lat, lon)
            val id = element["id"].asLong() ?: continue

            when ((element["type"] as? JsonPrimitive)?.contentOrNull) {
                "relation" -> routes += OsmTrail(
                    kind = OsmTrailKind.ROUTE,
                    osmId = id,
                    name = name,
                    ref = tags["ref"]?.takeIf { it.isNotBlank() },
                    network = networkLabel(tags["network"]),
                    lengthKm = parseLengthKm(tags["distance"]),
                    centerLat = lat,
                    centerLon = lon,
                    distanceFromOriginM = away,
                )
                "way" -> {
                    if (isPavement(tags)) continue
                    val key = name.lowercase()
                    val existing = pathGroups[key]
                    pathGroups[key] = if (existing == null) {
                        OsmTrail(OsmTrailKind.PATH, id, name, tags["ref"], null, null, lat, lon, away, wayIds = listOf(id))
                    } else {
                        // Same name again: count it, and keep whichever piece is nearest as the trail's position.
                        val nearer = away < existing.distanceFromOriginM
                        existing.copy(
                            segments = existing.segments + 1,
                            wayIds = existing.wayIds + id,
                            centerLat = if (nearer) lat else existing.centerLat,
                            centerLon = if (nearer) lon else existing.centerLon,
                            distanceFromOriginM = minOf(away, existing.distanceFromOriginM),
                        )
                    }
                }
            }
        }

        val routeNames = routes.map { it.name.lowercase() }.toSet()
        val all = routes + pathGroups.values.filter { it.name.lowercase() !in routeNames }

        val terms = if (query.isNullOrBlank()) emptyList() else SearchTerms.parse(query)
        val sorted = if (query.isNullOrBlank()) {
            all.sortedBy { it.distanceFromOriginM }
        } else {
            all.sortedWith(
                compareByDescending<OsmTrail> { matchCount(it.name, terms) }
                    .thenBy { relevance(it.name, query) }
                    .thenBy { if (it.kind == OsmTrailKind.ROUTE) 0 else 1 }
                    .thenBy { it.distanceFromOriginM }
            )
        }
        return sorted.take(MAX_RESULTS)
    }

    /** The lines in an `out geom` reply: a route's member ways in order, or the ways themselves. */
    fun parseGeometry(text: String): OsmGeometry {
        val segments = mutableListOf<List<GeoPoint>>()
        for (element in elements(text)) {
            when ((element["type"] as? JsonPrimitive)?.contentOrNull) {
                "relation" -> (element["members"] as? JsonArray)?.forEach { member ->
                    val m = member as? JsonObject ?: return@forEach
                    if ((m["type"] as? JsonPrimitive)?.contentOrNull == "way") {
                        line(m["geometry"])?.let { segments += it }
                    }
                }
                "way" -> line(element["geometry"])?.let { segments += it }
            }
        }
        return OsmGeometry(segments)
    }

    /** How many of the typed words appear in the name. */
    internal fun matchCount(name: String, terms: List<String>): Int {
        val n = name.lowercase()
        return terms.count { n.contains(it) }
    }

    /** Lower is better: exact name, then names starting with the query, then names containing it. */
    internal fun relevance(name: String, query: String): Int {
        val n = name.lowercase()
        val q = query.trim().lowercase()
        return when {
            n == q -> 0
            n.startsWith(q) -> 1
            n.split(' ', '-', '\u2019', '\'').any { it.startsWith(q) } -> 2
            else -> 3
        }
    }

    internal fun parseLengthKm(raw: String?): Double? {
        val match = Regex("""^\s*(\d+(?:[.,]\d+)?)\s*(km|mi|m)?\s*$""", RegexOption.IGNORE_CASE).find(raw.orEmpty()) ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        return when (match.groupValues[2].lowercase()) {
            "mi" -> value * 1.609344
            "m" -> value / 1000.0
            else -> value
        }.takeIf { it > 0.0 }
    }

    private fun networkLabel(code: String?) = when (code) {
        "iwn" -> "International"
        "nwn" -> "National"
        "rwn" -> "Regional"
        "lwn" -> "Local"
        else -> null
    }

    private fun isPavement(tags: Map<String, String?>) =
        tags["highway"] == "footway" && tags["footway"] in setOf("sidewalk", "crossing")

    private fun elements(text: String): List<JsonObject> =
        json.parseToJsonElement(text).jsonObject["elements"]?.jsonArray?.mapNotNull { it as? JsonObject }.orEmpty()

    private fun tags(element: JsonObject): Map<String, String?> =
        (element["tags"] as? JsonObject)?.mapValues { (it.value as? JsonPrimitive)?.contentOrNull }.orEmpty()

    private fun line(geometry: kotlinx.serialization.json.JsonElement?): List<GeoPoint>? {
        val points = (geometry as? JsonArray)?.mapNotNull { p ->
            val o = p as? JsonObject ?: return@mapNotNull null
            val lat = o["lat"].asDouble() ?: return@mapNotNull null
            val lon = o["lon"].asDouble() ?: return@mapNotNull null
            GeoPoint(lat, lon)
        }.orEmpty()
        return points.takeIf { it.size >= 2 }
    }

    private fun kotlinx.serialization.json.JsonElement?.asDouble(): Double? = (this as? JsonPrimitive)?.doubleOrNull
    private fun kotlinx.serialization.json.JsonElement?.asLong(): Long? = (this as? JsonPrimitive)?.longOrNull
}
