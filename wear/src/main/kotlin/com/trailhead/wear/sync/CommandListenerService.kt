package com.trailhead.wear.sync

import com.trailhead.wear.recording.Outbox
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.trailhead.core.sync.DataLayerContract
import com.trailhead.core.model.ExerciseState
import com.trailhead.core.sync.HikeCommand
import com.trailhead.core.sync.PlannedDistanceAck
import com.trailhead.core.sync.TrailCodec
import com.trailhead.wear.service.ExerciseRepository
import com.trailhead.wear.service.ExerciseService
import com.trailhead.wear.service.HikeRecorder

/**
 * Receives what the phone sends:
 *  - commands for a hike that is already running (starting one needs the permission prompts and a
 *    foreground start, so it stays on the watch), and
 *  - the route to follow, or its removal, and
 *  - its planned distance, which is acknowledged once stored.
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
            val changed = event.type == DataEvent.TYPE_CHANGED
            try {
                val path = event.dataItem.uri.path.orEmpty()
                if (path.startsWith(DataLayerContract.DATA_HIKE_ACK + "/")) {
                    if (changed) {
                        event.dataItem.uri.lastPathSegment?.let { Outbox(filesDir).acknowledge(it) }
                        Wearable.getDataClient(this).deleteDataItems(event.dataItem.uri)
                    }
                    continue
                }
                when (event.dataItem.uri.path) {
                    DataLayerContract.DATA_ACTIVE_ROUTE ->
                        if (changed) saveRoute(event.dataItem) else WatchRouteRepository.clear(this)
                    DataLayerContract.DATA_PLANNED_DISTANCE ->
                        if (changed) savePlannedDistance(event.dataItem) else WatchProgressRepository.clear(this)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not handle data from the phone", e)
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

    private fun savePlannedDistance(item: DataItem) {
        val bytes = DataMapItem.fromDataItem(item).dataMap.getByteArray(DataLayerContract.KEY_JSON) ?: return
        val value = TrailCodec.decodePlannedDistanceOrNull(bytes) ?: return
        val state = ExerciseRepository.snapshot.value.state
        val hikeStart = HikeRecorder.shared.recording.value.startedAtMs
            .takeIf { it > 0L && state != ExerciseState.IDLE && state != ExerciseState.ENDED }
        if (!WatchProgressRepository.received(this, value, hikeStart)) return // not stored, so no acknowledgment

        val ack = PutDataMapRequest.create(DataLayerContract.DATA_PLANNED_DISTANCE_ACK).apply {
            dataMap.putByteArray(DataLayerContract.KEY_JSON, TrailCodec.encode(PlannedDistanceAck(value.followId)))
        }.asPutDataRequest().setUrgent()
        Tasks.await(Wearable.getDataClient(this).putDataItem(ack))
    }

    private companion object {
        const val TAG = "TrailheadRoute"
    }
}
