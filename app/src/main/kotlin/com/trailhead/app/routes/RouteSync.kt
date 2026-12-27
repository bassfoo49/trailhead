package com.trailhead.app.routes

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import com.trailhead.core.model.SavedRoute
import com.trailhead.core.route.RouteBuilder
import com.trailhead.core.sync.PlannedDistance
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

    /** True once accepted for delivery. Only the watch's acknowledgment means it arrived. */
    suspend fun sendPlannedDistance(context: Context, value: PlannedDistance): Boolean = try {
        val request = PutDataMapRequest.create(DataLayerContract.DATA_PLANNED_DISTANCE).apply {
            dataMap.putByteArray(DataLayerContract.KEY_JSON, TrailCodec.encode(value))
        }.asPutDataRequest().setUrgent()
        Wearable.getDataClient(context).putDataItem(request).await()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        delete(context, DataLayerContract.DATA_PLANNED_DISTANCE) // don't leave an earlier route's distance
        false
    }

    /** Removes only the route line, keeping the planned distance. */
    suspend fun clearLine(context: Context): Boolean = delete(context, DataLayerContract.DATA_ACTIVE_ROUTE)

    /** Removes the route and its planned distance from the watch. */
    suspend fun clear(context: Context): Boolean {
        val route = delete(context, DataLayerContract.DATA_ACTIVE_ROUTE)
        val distance = delete(context, DataLayerContract.DATA_PLANNED_DISTANCE)
        return route && distance
    }

    private suspend fun delete(context: Context, path: String): Boolean = try {
        val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(path).build()
        Wearable.getDataClient(context).deleteDataItems(uri).await()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }
}
