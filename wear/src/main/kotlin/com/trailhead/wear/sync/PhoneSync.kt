package com.trailhead.wear.sync

import android.content.Context
import android.os.SystemClock
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import com.trailhead.core.model.HikePackage
import com.trailhead.core.model.WatchTelemetry
import com.trailhead.core.model.Waypoint
import com.trailhead.core.sync.DataLayerContract
import com.trailhead.core.sync.TrailCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Watch -> phone Data Layer transport.
 *  - Telemetry: MessageClient (live, best-effort, dropped if the phone is out of range).
 *  - Pins and the finished hike: DataClient (persisted by Google Play services and delivered
 *    whenever the phone next connects), so nothing is lost if the phone is away mid-hike.
 */
object PhoneSync {
    private const val NODE_CACHE_MS = 15_000L

    @Volatile private var cachedNodeIds: List<String> = emptyList()
    @Volatile private var cachedAtMs = 0L

    private suspend fun phoneNodes(context: Context): List<String> {
        val now = SystemClock.elapsedRealtime()
        if (cachedNodeIds.isNotEmpty() && now - cachedAtMs < NODE_CACHE_MS) return cachedNodeIds
        val info = Wearable.getCapabilityClient(context)
            .getCapability(DataLayerContract.CAPABILITY_PHONE, CapabilityClient.FILTER_REACHABLE)
            .await()
        cachedNodeIds = info.nodes.map { it.id }
        cachedAtMs = now
        return cachedNodeIds
    }

    private fun invalidateNodes() {
        cachedAtMs = 0L
    }

    /** True if at least one paired phone received the packet. */
    suspend fun sendTelemetry(context: Context, telemetry: WatchTelemetry): Boolean {
        return try {
            val nodes = phoneNodes(context)
            if (nodes.isEmpty()) return false
            val bytes = TrailCodec.encode(telemetry)
            val client = Wearable.getMessageClient(context)
            var delivered = false
            for (id in nodes) {
                try {
                    client.sendMessage(id, DataLayerContract.MSG_TELEMETRY, bytes).await()
                    delivered = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    invalidateNodes()
                }
            }
            delivered
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            invalidateNodes()
            false
        }
    }

    /** True once the pin has been accepted for delivery (it syncs when the phone is reachable). */
    suspend fun sendWaypoint(context: Context, waypoint: Waypoint): Boolean {
        val request = PutDataMapRequest.create(DataLayerContract.DATA_PENDING_WAYPOINT + waypoint.id).apply {
            dataMap.putByteArray(DataLayerContract.KEY_JSON, TrailCodec.encode(waypoint))
            dataMap.putLong(DataLayerContract.KEY_TS, System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()
        return put(context, request)
    }

    /**
     * Sends the finished hike as an Asset (DataItems are capped near 100 KB; assets are not).
     * True once accepted for delivery.
     */
    suspend fun sendHikePackage(context: Context, pkg: HikePackage): Boolean {
        val request = PutDataMapRequest.create("${DataLayerContract.DATA_HIKE_PACKAGE}/${pkg.summary.id}").apply {
            dataMap.putAsset(DataLayerContract.ASSET_PACKAGE, Asset.createFromBytes(TrailCodec.encode(pkg)))
            dataMap.putLong(DataLayerContract.KEY_TS, System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()
        return put(context, request)
    }

    private suspend fun put(context: Context, request: PutDataRequest): Boolean =
        try {
            Wearable.getDataClient(context).putDataItem(request).await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
}
