package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.MapArea
import kotlin.math.cos

/** What kind of way the catalog row came from, in words a hiker would use. */
enum class TrailKind(val label: String) {
    PATH("Path"),
    FOOTWAY("Footpath"),
    TRACK("Track"),
    BRIDLEWAY("Bridle path"),
    OTHER("Trail");

    companion object {
        fun fromFclass(fclass: String): TrailKind = when (fclass.trim().lowercase()) {
            "path" -> PATH
            "footway" -> FOOTWAY
            "track" -> TRACK
            "bridleway" -> BRIDLEWAY
            else -> OTHER
        }
    }
}

/** One trail in the offline catalog. Several states can live side by side: [uid] is unique across all of them. */
data class TrailRecord(
    /** "wa:dog_mountain_trail": region code and trail id, unique across the whole catalog. */
    val uid: String,
    val region: String,
    val trailId: String,
    val name: String,
    /** Normalised text the search index is built from (lower case, no punctuation, with common short forms added). */
    val searchName: String,
    /** The trail's length in miles (the CSV column called distance_miles). */
    val lengthMiles: Double,
    /** A representative point on the trail, used for nearby searches and for showing it on the map. */
    val lat: Double,
    val lon: Double,
    /** The OpenStreetMap highway class: path, footway, track or bridleway. */
    val fclass: String,
    /** False for forest roads, streets and city walkways, which are hidden unless asked for. */
    val hiking: Boolean,
    val ref: String?,
    val osmId: Long?,
) {
    val point: GeoPoint get() = GeoPoint(lat, lon)
    val kind: TrailKind get() = TrailKind.fromFclass(fclass)
}

/** A search result: the trail, how far it is from where the search was centred, and how well it matched. */
data class TrailHit(val trail: TrailRecord, val distanceMiles: Double?, val score: Double = 0.0)

/**
 * A trail's lines for display: one list of points per separate piece, and the area to zoom to when showing it.
 * [clusters] is how many separate places the pieces fall in (1 for most trails) and [spreadMiles] the largest distance
 * between two of those places; a trail with several clusters is really several trails sharing one name.
 */
data class TrailGeometry(
    val parts: List<List<GeoPoint>>,
    val fit: MapArea?,
    val clusters: Int = 1,
    val spreadMiles: Double = 0.0,
)

/** One place where a trail meets another: the other trail, and the shared point (a junction). */
data class TrailLink(val other: TrailRecord, val lat: Double, val lon: Double, val shared: Int)

/** How a name search matched, so the screen can say "no exact match, showing the closest". */
enum class MatchMode { EXACT, FUZZY, PARTIAL }

data class NameSearchResult(val hits: List<TrailHit>, val mode: MatchMode)

/** One loaded region (state) of the catalog. */
data class RegionInfo(
    val region: String,
    val version: String,
    val trailCount: Int,
    val bounds: MapArea,
) {
    val label: String get() = RegionNames.label(region)
}

/** The areas the offline catalog covers, so a search elsewhere can say so instead of just finding nothing. */
data class CatalogCoverage(val regions: List<RegionInfo>) {
    val isEmpty: Boolean get() = regions.isEmpty()
    val trailCount: Int get() = regions.sumOf { it.trailCount }

    /** True if the point is inside, or within [marginMiles] of, a loaded region's bounding box. */
    fun covers(lat: Double, lon: Double, marginMiles: Double = 10.0): Boolean = regions.any { r ->
        val dLat = marginMiles / GeoSearch.MILES_PER_DEGREE_LAT
        val dLon = marginMiles / (GeoSearch.MILES_PER_DEGREE_LAT * cos(Math.toRadians(lat)).coerceAtLeast(0.01))
        lat in (r.bounds.south - dLat)..(r.bounds.north + dLat) && lon in (r.bounds.west - dLon)..(r.bounds.east + dLon)
    }

    /** "Washington" or "Washington and Oregon". */
    fun describe(): String = regions.map { it.label }.distinct().sorted().let { names ->
        when (names.size) {
            0 -> "no states"
            1 -> names[0]
            2 -> "${names[0]} and ${names[1]}"
            else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
        }
    }
}

object RegionNames {
    private val NAMES = mapOf(
        "wa" to "Washington", "or" to "Oregon", "id" to "Idaho", "mt" to "Montana", "ca" to "California",
        "nv" to "Nevada", "ut" to "Utah", "az" to "Arizona", "co" to "Colorado", "wy" to "Wyoming",
    )

    fun label(code: String): String = NAMES[code.lowercase()] ?: code.uppercase()
}

/** The contract the screens use. Only the local database implements it: no trail lookup ever touches the network. */
interface TrailCatalog : TrailContextSource {
    /** Trails whose representative point is within [radiusMiles] of the point, nearest first. */
    suspend fun nearby(
        lat: Double,
        lon: Double,
        radiusMiles: Double = DEFAULT_RADIUS_MILES,
        includeRoads: Boolean = false,
        limit: Int = 200,
    ): List<TrailHit>

    /** Trails matching what the user typed (partial words and small typos are fine); [near] adds distance and a nudge for closer ones. */
    suspend fun searchByName(
        query: String,
        near: GeoPoint? = null,
        includeRoads: Boolean = false,
        limit: Int = 60,
    ): NameSearchResult

    suspend fun coverage(): CatalogCoverage

    /** True if the catalog holds lines for this trail. Cheap: nothing is decoded. */
    suspend fun hasGeometry(uid: String): Boolean

    /** The trail's lines as separate pieces, plus the area to zoom to, or null if the catalog has none for it. */
    suspend fun previewGeometry(uid: String): TrailGeometry?

    /** The trail with this id, or null if the catalog has no such trail. */
    suspend fun trail(uid: String): TrailRecord?

    /** Every trail with exactly this name (one per place it is used). Used to find a saved trail again after an update. */
    suspend fun trailsNamed(name: String): List<TrailRecord>

    /** All pieces joined in the order stored. Not a followable path: the pieces are not ordered or connected. */
    suspend fun geometry(uid: String): List<GeoPoint>?

    companion object {
        const val DEFAULT_RADIUS_MILES = 15.0
    }
}
