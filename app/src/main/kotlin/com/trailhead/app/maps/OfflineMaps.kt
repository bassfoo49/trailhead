package com.trailhead.app.maps

import android.content.Context
import android.util.Log
import com.trailhead.core.geo.MapArea
import com.trailhead.core.geo.TileMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/** One downloaded (or downloading) map area for one base map. */
data class PackInfo(
    val id: Long,
    val name: String,
    val layer: MapLayer,
    val bytes: Long,
    val fraction: Float,
    val complete: Boolean,
    val failed: Boolean = false,
    val message: String? = null,
    /** The area the pack covers, if it could be read back from the pack. */
    val bounds: MapArea? = null,
    /** The basic whole-country map: kept for good, so the Hike map is never an empty box. */
    val isBase: Boolean = false,
)

/** What [OfflineMaps.ensureBaseMap] did, so the screens can say it in words. */
enum class BaseMapStatus { READY, DOWNLOADING, STARTED, NEEDS_WIFI, OFFLINE }

/** Estimated size of a download, shown to the user before it starts. */
data class DownloadEstimate(val tilesPerLayer: Long, val totalTiles: Long, val bytes: Long) {
    val tooLarge: Boolean get() = tilesPerLayer > OfflineMaps.MAX_TILES_PER_LAYER
}

/**
 * Offline map packs, stored by MapLibre's own offline database. A pack is tied to one base map style, so
 * downloading "Topo + Satellite" for an area creates two packs. All calls run on the main thread.
 */
object OfflineMaps {
    /** Map zooms (512-pixel scale) to download: roughly tile levels 8 through 16 for these 256-pixel tiles. */
    const val MIN_ZOOM = 7.0
    const val MAX_ZOOM = 15.0
    private const val ESTIMATE_MIN_TILE_ZOOM = 8
    private const val ESTIMATE_MAX_TILE_ZOOM = 16

    /** Guard against accidentally pulling a huge area from a public service. */
    const val MAX_TILES_PER_LAYER = 12_000L

    private val _packs = MutableStateFlow<List<PackInfo>>(emptyList())
    val packs: StateFlow<List<PackInfo>> = _packs.asStateFlow()

    private const val TAG = "OfflineMaps"

    /**
     * The basic map: the contiguous United States from zoomed-out down to roughly state and county level
     * (about 11 MB). It is what the Hike map falls back on, and "Delete all" and "Clear cache" leave it alone.
     */
    val BASE_AREA = MapArea(south = 24.0, west = -125.5, north = 49.8, east = -66.5)
    private const val BASE_MIN_ZOOM = 0.0
    private const val BASE_MAX_ZOOM = 6.0
    const val BASE_SIZE_MB = 11

    private val baseLock = Mutex()

    private val regions = mutableMapOf<Long, OfflineRegion>()

    private fun manager(context: Context): OfflineManager {
        MapLibre.getInstance(context.applicationContext)
        return OfflineManager.getInstance(context.applicationContext)
    }

    /** Conservative: counts the deepest tile level, so the real download is the same size or smaller. */
    fun estimate(area: MapArea, layers: Set<MapLayer>): DownloadEstimate {
        val tiles = TileMath.tileCount(area, ESTIMATE_MIN_TILE_ZOOM, ESTIMATE_MAX_TILE_ZOOM)
        return DownloadEstimate(
            tilesPerLayer = tiles,
            totalTiles = tiles * layers.size,
            bytes = layers.sumOf { tiles * it.averageTileBytes },
        )
    }

    suspend fun refresh(context: Context) = withContext(Dispatchers.Main) {
        val found = suspendCoroutine<List<OfflineRegion>> { cont ->
            manager(context).listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
                override fun onList(offlineRegions: Array<OfflineRegion>?) {
                    cont.resume(offlineRegions?.toList().orEmpty())
                }

                override fun onError(error: String) {
                    cont.resume(emptyList())
                }
            })
        }
        regions.clear()
        found.forEach { regions[it.id] = it }
        _packs.value = found.map { infoFor(it, statusOf(it)) }.sortedBy { it.name.lowercase() }
    }

    suspend fun startDownload(context: Context, name: String, layer: MapLayer, area: MapArea, base: Boolean = false) =
        withContext(Dispatchers.Main) {
            val bounds = LatLngBounds.Builder()
                .include(LatLng(area.north, area.east))
                .include(LatLng(area.south, area.west))
                .build()
            // The downloader needs an http(s) style URL; see LocalStyleServer.
            val styleUrl = LocalStyleServer.start(context) + "/" + layer.assetName
            Log.i(TAG, "Creating ${layer.name} pack \"$name\" from $styleUrl")
            val definition = OfflineTilePyramidRegionDefinition(
                styleUrl, bounds,
                if (base) BASE_MIN_ZOOM else MIN_ZOOM,
                if (base) BASE_MAX_ZOOM else MAX_ZOOM,
                context.resources.displayMetrics.density,
            )
            val metadata = JSONObject().put("name", name).put("layer", layer.name).put("base", base).toString().toByteArray()
            suspendCoroutine<Unit> { cont ->
                manager(context).createOfflineRegion(
                    definition,
                    metadata,
                    object : OfflineManager.CreateOfflineRegionCallback {
                        override fun onCreate(offlineRegion: OfflineRegion) {
                            Log.i(TAG, "Pack created, id=${offlineRegion.id}")
                            download(offlineRegion)
                            cont.resume(Unit)
                        }

                        override fun onError(error: String) {
                            Log.e(TAG, "Could not create pack: $error")
                            cont.resume(Unit)
                        }
                    },
                )
            }
        }

    /**
     * Clears the temporary map cache: tiles kept just because they were looked at. Downloaded areas are not
     * touched. (This is why a deleted area can still look sharp: the same tiles were also in this cache.)
     */
    suspend fun clearCache(context: Context): Boolean = withContext(Dispatchers.Main) {
        suspendCoroutine { cont ->
            manager(context).clearAmbientCache(object : OfflineManager.FileSourceCallback {
                override fun onSuccess() {
                    cont.resume(true)
                }

                override fun onError(message: String) {
                    Log.e(TAG, "Could not clear the map cache: $message")
                    cont.resume(false)
                }
            })
        }
    }

    suspend fun deleteAll(context: Context) {
        refresh(context)
        packs.value.filter { !it.isBase }.map { it.id }.forEach { delete(it) }
    }

    /**
     * Makes sure the basic map is on the phone: downloads it if missing and finishes it if it was interrupted.
     * Without [allowMetered] it waits for Wi-Fi, so no mobile data is spent without being asked.
     */
    suspend fun ensureBaseMap(context: Context, allowMetered: Boolean = false): BaseMapStatus = baseLock.withLock {
        refresh(context)
        val existing = packs.value.firstOrNull { it.isBase }
        if (existing != null && existing.complete) return@withLock BaseMapStatus.READY
        if (!NetworkStatus.isOnline(context)) {
            return@withLock if (existing != null) BaseMapStatus.DOWNLOADING else BaseMapStatus.OFFLINE
        }
        if (existing != null) {
            resume(existing.id)
            return@withLock BaseMapStatus.DOWNLOADING
        }
        if (!allowMetered && NetworkStatus.isMetered(context)) return@withLock BaseMapStatus.NEEDS_WIFI
        startDownload(context, "Basic US map", MapLayer.TOPO, BASE_AREA, base = true)
        BaseMapStatus.STARTED
    }

    /** Continues a pack that was interrupted, for example by closing the app mid-download. */
    suspend fun resume(id: Long) = withContext(Dispatchers.Main) { regions[id]?.let { download(it) } }

    suspend fun delete(id: Long) = withContext(Dispatchers.Main) {
        if (packs.value.firstOrNull { it.id == id }?.isBase == true) return@withContext // the basic map is never deleted
        val region = regions[id] ?: return@withContext
        region.setObserver(null)
        region.setDownloadState(OfflineRegion.STATE_INACTIVE)
        suspendCoroutine<Unit> { cont ->
            region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                override fun onDelete() {
                    cont.resume(Unit)
                }

                override fun onError(error: String) {
                    cont.resume(Unit)
                }
            })
        }
        regions.remove(id)
        _packs.update { list -> list.filter { it.id != id } }
    }

    private fun download(region: OfflineRegion) {
        regions[region.id] = region
        region.setObserver(object : OfflineRegion.OfflineRegionObserver {
            override fun onStatusChanged(status: OfflineRegionStatus) {
                Log.d(TAG, "Pack ${region.id}: ${status.completedResourceCount}/${status.requiredResourceCount} " +
                    "resources, ${status.completedResourceSize} bytes, complete=${status.isComplete}")
                publish(infoFor(region, status))
                if (status.isComplete) {
                    region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                    region.setObserver(null)
                }
            }

            override fun onError(error: OfflineRegionError) {
                Log.e(TAG, "Pack ${region.id} error: reason=${error.reason} message=${error.message}")
                publish(infoFor(region, null).copy(failed = true, message = error.message))
            }

            override fun mapboxTileCountLimitExceeded(limit: Long) {
                Log.e(TAG, "Pack ${region.id}: tile limit $limit exceeded")
                publish(infoFor(region, null).copy(failed = true, message = "Download limit reached"))
            }
        })
        region.setDownloadState(OfflineRegion.STATE_ACTIVE)
    }

    private fun publish(info: PackInfo) {
        _packs.update { list -> (list.filter { it.id != info.id } + info).sortedBy { it.name.lowercase() } }
    }

    private suspend fun statusOf(region: OfflineRegion): OfflineRegionStatus? = suspendCoroutine { cont ->
        region.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
            override fun onStatus(status: OfflineRegionStatus?) {
                cont.resume(status)
            }

            override fun onError(error: String?) {
                cont.resume(null)
            }
        })
    }

    private fun infoFor(region: OfflineRegion, status: OfflineRegionStatus?): PackInfo {
        val meta = runCatching { JSONObject(String(region.metadata)) }.getOrNull()
        val layer = meta?.optString("layer")?.let { n -> MapLayer.entries.firstOrNull { it.name == n } } ?: MapLayer.TOPO
        val area = (region.definition as? OfflineTilePyramidRegionDefinition)?.bounds?.let {
            MapArea(it.latitudeSouth, it.longitudeWest, it.latitudeNorth, it.longitudeEast)
        }
        val required = status?.requiredResourceCount ?: 0L
        val done = status?.completedResourceCount ?: 0L
        return PackInfo(
            id = region.id,
            name = meta?.optString("name")?.takeIf { it.isNotBlank() } ?: "Map area",
            layer = layer,
            bytes = status?.completedResourceSize ?: 0L,
            fraction = if (required > 0) (done.toFloat() / required).coerceIn(0f, 1f) else 0f,
            complete = status?.isComplete == true,
            bounds = area,
            isBase = meta?.optBoolean("base", false) == true,
        )
    }
}
