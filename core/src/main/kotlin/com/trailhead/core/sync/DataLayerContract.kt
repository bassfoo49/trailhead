package com.trailhead.core.sync

import com.trailhead.core.model.HikePackage
import com.trailhead.core.model.Waypoint
import com.trailhead.core.model.WatchTelemetry
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Single source of truth for Wearable Data Layer paths and capability names. */
object DataLayerContract {
    // Capabilities (declared in each module's res/values/wear.xml)
    const val CAPABILITY_PHONE = "trailhead_phone"
    const val CAPABILITY_WATCH = "trailhead_watch"

    // MessageClient: low-latency, fire-and-forget, only delivered if the peer is connected
    const val MSG_TELEMETRY = "/th/msg/telemetry"   // watch -> phone, ~1 Hz
    const val MSG_WAYPOINT = "/th/msg/waypoint"     // watch -> phone (also queued via DataClient fallback)
    const val MSG_SOS = "/th/msg/sos"               // watch -> phone, high priority
    const val MSG_COMMAND = "/th/msg/command"       // phone <-> watch: HikeCommand

    // DataClient: persisted + synced state
    const val DATA_ACTIVE_ROUTE = "/th/data/route/active"   // phone -> watch, simplified GPX polyline
    const val DATA_HIKE_ACK = "/th/data/hike/ack"           // phone -> watch: this hike is saved
    const val KEY_SHA256 = "sha256"
    const val KEY_POINTS = "points"
    const val DATA_HIKE_PACKAGE = "/th/data/hike/package"   // watch -> phone, Asset key = ASSET_PACKAGE
    const val DATA_PENDING_WAYPOINT = "/th/data/waypoint/"  // + waypoint id; offline-safe pin queue

    // Estimated Progress: planned distance only, no geometry
    const val DATA_PLANNED_DISTANCE = "/th/data/progress/planned"   // phone -> watch: PlannedDistance
    const val DATA_PLANNED_DISTANCE_ACK = "/th/data/progress/ack"   // watch -> phone: PlannedDistanceAck

    const val ASSET_PACKAGE = "package_json"
    const val KEY_JSON = "json"
    const val KEY_TS = "ts"
    const val ASSET_ROUTE = "route_json"
}

@Serializable
enum class HikeCommand { START, PAUSE, RESUME, END, SOS_CANCEL }

/** Phone -> watch: heavily simplified polyline so the breadcrumb screen stays tiny. */
@Serializable
data class WatchRoute(
    val name: String,
    /** Flat [lat0, lon0, lat1, lon1, ...] after Douglas-Peucker; target <= ~500 points. */
    val latLon: DoubleArray,
    val totalDistanceM: Double,
)

/** Phone -> watch, once per Follow. */
@Serializable
data class PlannedDistance(
    /** New for every Follow, so a value from an earlier Follow of the same route can be told apart. */
    val followId: String,
    val routeId: String,
    /** Null when the route has no usable distance; the watch then shows progress as unavailable. */
    val distanceM: Double? = null,
) {
    companion object {
        /** Drops unusable distances, which JSON could not carry anyway (NaN, infinity). */
        fun of(followId: String, routeId: String, distanceM: Double) =
            PlannedDistance(followId, routeId, distanceM.takeIf { it.isFinite() && it > 0.0 })
    }
}

/** Watch -> phone: this Follow's value has been stored on the watch. */
@Serializable
data class PlannedDistanceAck(val followId: String)

/** Shared JSON codec so both ends agree on encoding. */
object TrailCodec {
    val json = Json {
        ignoreUnknownKeys = true   // forward-compat when one device updates first
        encodeDefaults = true
        explicitNulls = false
    }

    fun encode(t: WatchTelemetry): ByteArray = json.encodeToString(t).toByteArray()
    fun decodeTelemetry(b: ByteArray): WatchTelemetry = json.decodeFromString(b.decodeToString())

    fun encode(w: Waypoint): ByteArray = json.encodeToString(w).toByteArray()
    fun decodeWaypoint(b: ByteArray): Waypoint = json.decodeFromString(b.decodeToString())

    fun encode(c: HikeCommand): ByteArray = json.encodeToString(c).toByteArray()
    fun decodeCommand(b: ByteArray): HikeCommand = json.decodeFromString(b.decodeToString())

    fun encode(p: HikePackage): ByteArray = json.encodeToString(p).toByteArray()
    fun decodePackage(b: ByteArray): HikePackage = json.decodeFromString(b.decodeToString())

    fun encode(r: WatchRoute): ByteArray = json.encodeToString(r).toByteArray()
    fun decodeRoute(b: ByteArray): WatchRoute = json.decodeFromString(b.decodeToString())

    fun encode(p: PlannedDistance): ByteArray = json.encodeToString(p).toByteArray()
    fun decodePlannedDistanceOrNull(b: ByteArray): PlannedDistance? =
        runCatching { json.decodeFromString<PlannedDistance>(b.decodeToString()) }.getOrNull()

    fun encode(a: PlannedDistanceAck): ByteArray = json.encodeToString(a).toByteArray()
    fun decodePlannedDistanceAckOrNull(b: ByteArray): PlannedDistanceAck? =
        runCatching { json.decodeFromString<PlannedDistanceAck>(b.decodeToString()) }.getOrNull()
}
