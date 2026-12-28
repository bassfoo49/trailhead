package com.trailhead.app.sync

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.trailhead.app.routing.RoutingDatabase
import com.trailhead.core.recording.SafeImport
import com.trailhead.core.sync.DataLayerContract
import com.trailhead.core.sync.TrailCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Saves finished hikes from the watch, both as they arrive and any left waiting. */
object PackageInbox {
    private const val TAG = "TrailheadSync"

    @Synchronized
    fun handle(context: Context, item: DataItem) {
        val app = context.applicationContext
        val client = Wearable.getDataClient(app)
        val asset = DataMapItem.fromDataItem(item).dataMap.getAsset(DataLayerContract.ASSET_PACKAGE) ?: return
        val bytes = Tasks.await(client.getFdForAsset(asset)).inputStream.use { it.readBytes() }
        val pkg = TrailCodec.decodePackage(bytes)

        val pending = PendingHikeStore(app)
        val result = SafeImport(app.filesDir).import(pkg, pending.load(), pending::remove)
        if (result != SafeImport.Result.DUPLICATE) {
            HikeMarker.ended(app)
            RoutingDatabase.cleanUpIfIdle(app)
            PhoneRepository.onHikeSaved(HikeStore(app).summaries())
        }
        Log.i(TAG, "Hike ${pkg.summary.id}: $result, ${pkg.track.size} points")

        val host = item.uri.host ?: return
        if (result != SafeImport.Result.DUPLICATE) {
            val pins = Uri.Builder().scheme("wear").authority(host).path(DataLayerContract.DATA_PENDING_WAYPOINT).build()
            Tasks.await(client.deleteDataItems(pins, DataClient.FILTER_PREFIX))
        }
        Tasks.await(client.deleteDataItems(item.uri))
    }

    /** Retries packages that arrived but were never saved, for example after a crash. */
    suspend fun retryWaiting(context: Context) = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.Builder().scheme("wear").path(DataLayerContract.DATA_HIKE_PACKAGE).build()
            val buffer = Tasks.await(Wearable.getDataClient(context).getDataItems(uri, DataClient.FILTER_PREFIX))
            val items = try { buffer.map { it.freeze() } } finally { buffer.release() }
            items.forEach { item ->
                runCatching { handle(context, item) }.onFailure { Log.w(TAG, "Retry failed", it) }
            }
        }.onFailure { Log.w(TAG, "Could not check for waiting hikes", it) }
        Unit
    }
}
