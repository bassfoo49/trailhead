package com.trailhead.core.catalog

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * A trail the user saved. It keeps the name, a point and the catalog version along with the id, because trail ids are
 * renumbered by every export of the catalog: after an update the id alone could point at a different trail.
 */
@Serializable
data class SavedTrail(
    val uid: String,
    val name: String,
    val region: String,
    val lat: Double,
    val lon: Double,
    val catalogVersion: String,
    val savedAtMs: Long,
)

object SavedTrailMatching {
    /** The same name this close to the saved point is the same trail, whatever its id now is. */
    const val SAME_PLACE_MILES = 5.0

    /** When re-finding a saved trail after an update, a same-named trail this near is accepted. */
    const val RELINK_MILES = 25.0

    fun snapshot(trail: TrailRecord, catalogVersion: String, nowMs: Long) =
        SavedTrail(trail.uid, trail.name, trail.region, trail.lat, trail.lon, catalogVersion, nowMs)

    /** Whether [saved] is this trail. The id only counts while the catalog is still the version it was saved from. */
    fun matches(saved: SavedTrail, trail: TrailRecord, currentVersion: String?): Boolean {
        if (currentVersion != null && saved.catalogVersion == currentVersion && saved.uid == trail.uid) return true
        return saved.name == trail.name &&
            GeoSearch.milesBetween(saved.lat, saved.lon, trail.lat, trail.lon) <= SAME_PLACE_MILES
    }

    /** The trail a saved entry now refers to, chosen from the trails that have its name; null if none is near enough. */
    fun relink(saved: SavedTrail, namedTrails: List<TrailRecord>): TrailRecord? =
        namedTrails
            .filter { it.name == saved.name }
            .minByOrNull { GeoSearch.milesBetween(saved.lat, saved.lon, it.lat, it.lon) }
            ?.takeIf { GeoSearch.milesBetween(saved.lat, saved.lon, it.lat, it.lon) <= RELINK_MILES }
}

/** Saved trails as the text kept on the phone. A damaged file reads as an empty list rather than crashing the app. */
object SavedTrailsCodec {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(SavedTrail.serializer())

    fun encode(trails: List<SavedTrail>): String = json.encodeToString(serializer, trails)

    fun decode(text: String): List<SavedTrail> = runCatching { json.decodeFromString(serializer, text) }.getOrDefault(emptyList())
}
