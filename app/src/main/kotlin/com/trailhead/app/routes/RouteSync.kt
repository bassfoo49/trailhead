package com.trailhead.app.routes

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import com.trailhead.core.model.SavedRoute
import com.trailhead.core.route.RouteBuilder
import com.trailhead.core.sync.DataLayerContract
import com.trailhead.core.sync.TrailCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Sends the route being followed to the watch's breadcrumb screen. The Data Layer keeps the item and
 * delivers it whenever the watch is reachable, so this works even if the watch is out of range right now.
 */
object RouteSync {
    /** True once the route has been accepted for delivery to the watch. */
    suspend fun send(context: Context, route: SavedRoute): Boolean = try {
        val bytes = TrailCodec.encode(RouteBuilder.forWatch(route))
        val request = PutDataMapRequest.create(DataLayerContract.DATA_ACTIVE_ROUTE).apply {
            dataMap.putAsset(DataLayerContract.ASSET_ROUTE, Asset.createFromBytes(bytes))
            dataMap.putLong(DataLayerContract.KEY_TS, System.currentTimeMillis()) // changes every time, so the watch always sees an update
        }.asPutDataRequest().setUrgent()
        Wearable.getDataClient(context).putDataItem(request).await()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    /** Removes the route from the watch. */
    suspend fun clear(context: Context): Boolean = try {
        val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(DataLayerContract.DATA_ACTIVE_ROUTE).build()
        Wearable.getDataClient(context).deleteDataItems(uri).await()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }
}
