package com.trailhead.app.sync

import android.content.Context
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import com.trailhead.core.sync.DataLayerContract
import com.trailhead.core.sync.HikeCommand
import com.trailhead.core.sync.TrailCodec
import kotlinx.coroutines.tasks.await

/** Phone -> watch commands. Starting a hike is deliberately not offered: that happens on the watch. */
object WatchCommands {
    /** True if a paired watch running Trailhead is currently reachable. */
    suspend fun isWatchReachable(context: Context): Boolean =
        Wearable.getCapabilityClient(context)
            .getCapability(DataLayerContract.CAPABILITY_WATCH, CapabilityClient.FILTER_REACHABLE)
            .await()
            .nodes
            .isNotEmpty()

    /** True if the command reached at least one paired watch. */
    suspend fun send(context: Context, command: HikeCommand): Boolean {
        val nodes = Wearable.getCapabilityClient(context)
            .getCapability(DataLayerContract.CAPABILITY_WATCH, CapabilityClient.FILTER_REACHABLE)
            .await()
            .nodes
        if (nodes.isEmpty()) return false
        val bytes = TrailCodec.encode(command)
        val client = Wearable.getMessageClient(context)
        var delivered = false
        for (node in nodes) {
            client.sendMessage(node.id, DataLayerContract.MSG_COMMAND, bytes).await()
            delivered = true
        }
        return delivered
    }
}
