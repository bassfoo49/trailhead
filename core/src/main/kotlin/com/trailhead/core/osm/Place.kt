package com.trailhead.core.osm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** A town, address or park found by name, used as the centre of a trail search. */
data class Place(val name: String, val detail: String, val lat: Double, val lon: Double)

/** Reads the reply of the OpenStreetMap place-search service (Nominatim, jsonv2 format). */
object PlaceParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): List<Place> {
        val array = json.parseToJsonElement(text) as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val lat = (o["lat"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
            val lon = (o["lon"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return@mapNotNull null
            val display = (o["display_name"] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
            val name = (o["name"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: shortLabel(display)
                ?: return@mapNotNull null
            Place(name = name, detail = display.ifEmpty { name }, lat = lat, lon = lon)
        }
    }

    /** The start of an address; a bare house number ("7317") is joined to the street so the label means something. */
    private fun shortLabel(display: String): String? {
        val parts = display.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val first = parts.firstOrNull() ?: return null
        val isHouseNumber = first.length <= 8 && first.any { it.isDigit() } && first.none { it == ' ' }
        return if (isHouseNumber && parts.size > 1) "$first ${parts[1]}" else first
    }
}
