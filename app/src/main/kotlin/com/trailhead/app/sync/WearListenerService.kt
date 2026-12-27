package com.trailhead.app.sync

import android.net.Uri
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.trailhead.app.routes.RouteRepository
import com.trailhead.app.routing.RoutingDatabase
import com.trailhead.core.live.HikePhase
import com.trailhead.core.sync.DataLayerContract
import com.trailhead.core.sync.TrailCodec

/**
 * Receives everything the watch sends. Play services calls these methods on a background thread,
 * so blocking Tasks are fine here.
 *   MessageClient, path /th/msg/telemetry: live telemetry for the HUD
 *   DataClient, paths under /th/data/waypoint/: pins dropped mid-hike
 *   DataClient, paths under /th/data/hike/package/: the finished hike (asset), saved to the logbook
 */
class WearListenerService : WearableListenerService() {

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != DataLayerContract.MSG_TELEMETRY) return
        runCatching { TrailCodec.decodeTelemetry(event.data) }
            .onSuccess {
                val before = PhoneRepository.live.value.phase
                PhoneRepository.onTelemetry(it)
                if (before != HikePhase.ACTIVE && PhoneRepository.live.value.phase == HikePhase.ACTIVE) {
                    PhoneRepository.noteHikeStarted(applicationContext)
                }
                when (PhoneRepository.live.value.phase) {
                    HikePhase.ACTIVE -> HikeMarker.seen(applicationContext)
                    HikePhase.ENDED -> {
                        HikeMarker.ended(applicationContext)
                        RoutingDatabase.cleanUpIfIdle(applicationContext)
                    }
                    HikePhase.NONE -> Unit
                }
            }
            .onFailure { Log.w(TAG, "Bad telemetry packet", it) }
    }

    override fun onDataChanged(events: DataEventBuffer) {
        for (event in events) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            val item = event.dataItem
            val path = item.uri.path ?: continue
            try {
                when {
                    path == DataLayerContract.DATA_PLANNED_DISTANCE_ACK -> handleProgressAck(item)
                    path.startsWith(DataLayerContract.DATA_PENDING_WAYPOINT) -> handleWaypoint(item)
                    path.startsWith(DataLayerContract.DATA_HIKE_PACKAGE) -> handlePackage(item)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to handle $path", e)
            }
        }
    }

    private fun handleProgressAck(item: DataItem) {
        val bytes = DataMapItem.fromDataItem(item).dataMap.getByteArray(DataLayerContract.KEY_JSON) ?: return
        val ack = TrailCodec.decodePlannedDistanceAckOrNull(bytes) ?: return
        RouteRepository.onWatchAck(applicationContext, ack.followId)
    }

    private fun handleWaypoint(item: DataItem) {
        val bytes = DataMapItem.fromDataItem(item).dataMap.getByteArray(DataLayerContract.KEY_JSON) ?: return
        PhoneRepository.onWaypoint(TrailCodec.decodeWaypoint(bytes))
    }

    private fun handlePackage(item: DataItem) {
        val client = Wearable.getDataClient(this)
        val asset = DataMapItem.fromDataItem(item).dataMap.getAsset(DataLayerContract.ASSET_PACKAGE) ?: return
        val bytes = Tasks.await(client.getFdForAsset(asset)).inputStream.use { it.readBytes() }
        val pkg = TrailCodec.decodePackage(bytes)

        val store = HikeStore(applicationContext)
        store.save(pkg)
        // Photos and pins the user added on the phone during the hike now belong to this hike.
        val pending = PendingHikeStore(applicationContext)
        val meta = pending.load()
        store.saveMeta(pkg.summary.id, meta)
        // A hike that followed a route takes the trail's name, in the list as well as on its detail page.
        meta.trailName?.let { store.rename(pkg.summary.id, it) }
        pending.clear()
        HikeMarker.ended(applicationContext)
        RoutingDatabase.cleanUpIfIdle(applicationContext)
        PhoneRepository.onHikeSaved(store.summaries())
        Log.i(TAG, "Saved hike ${pkg.summary.id}: ${pkg.track.size} points, ${pkg.waypoints.size} pins")

        // The hike is safely stored, so free the watch-side sync queue.
        val host = item.uri.host ?: return
        val base = Uri.Builder().scheme("wear").authority(host)
        Tasks.await(client.deleteDataItems(base.path(DataLayerContract.DATA_PENDING_WAYPOINT).build(), DataClient.FILTER_PREFIX))
        Tasks.await(client.deleteDataItems(item.uri))
    }

    private companion object {
        const val TAG = "TrailheadSync"
    }
}
