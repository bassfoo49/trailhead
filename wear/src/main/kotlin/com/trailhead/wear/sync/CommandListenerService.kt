package com.trailhead.wear.sync

import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.trailhead.core.sync.DataLayerContract
import com.trailhead.core.sync.HikeCommand
import com.trailhead.core.sync.TrailCodec
import com.trailhead.wear.service.ExerciseService

/**
 * Receives what the phone sends:
 *  - commands for a hike that is already running (starting one needs the permission prompts and a
 *    foreground start, so it stays on the watch), and
 *  - the route to follow, or its removal.
 * Play services calls these on a background thread, so blocking Tasks are fine here.
 */
class CommandListenerService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != DataLayerContract.MSG_COMMAND) return
        val command = runCatching { TrailCodec.decodeCommand(event.data) }.getOrNull() ?: return
        when (command) {
            HikeCommand.PAUSE -> ExerciseService.pause(this)
            HikeCommand.RESUME -> ExerciseService.resume(this)
            HikeCommand.END -> ExerciseService.end(this)
            HikeCommand.START, HikeCommand.SOS_CANCEL -> Unit
        }
    }

    override fun onDataChanged(events: DataEventBuffer) {
        for (event in events) {
            if (event.dataItem.uri.path != DataLayerContract.DATA_ACTIVE_ROUTE) continue
            try {
                when (event.type) {
                    DataEvent.TYPE_CHANGED -> saveRoute(event.dataItem)
                    DataEvent.TYPE_DELETED -> WatchRouteRepository.clear(this)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not handle the route from the phone", e)
            }
        }
    }

    private fun saveRoute(item: DataItem) {
        val asset = DataMapItem.fromDataItem(item).dataMap.getAsset(DataLayerContract.ASSET_ROUTE) ?: return
        val bytes = Tasks.await(Wearable.getDataClient(this).getFdForAsset(asset)).inputStream.use { it.readBytes() }
        val route = TrailCodec.decodeRoute(bytes)
        WatchRouteRepository.set(this, route)
        Log.i(TAG, "Route \"${route.name}\" received: ${route.latLon.size / 2} points")
    }

    private companion object {
        const val TAG = "TrailheadRoute"
    }
}
