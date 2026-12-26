package com.trailhead.wear.sync

import android.content.Context
import com.trailhead.core.sync.PlannedDistance
import com.trailhead.core.sync.ProgressSlot
import com.trailhead.core.sync.TrailCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import java.io.File

/** The planned distance for Estimated Progress, in its own file so it survives the app closing. */
object WatchProgressRepository {
    private val _slot = MutableStateFlow(ProgressSlot())
    val slot: StateFlow<ProgressSlot> = _slot.asStateFlow()

    private var loaded = false

    private fun file(context: Context) = File(context.applicationContext.filesDir, "planned-distance.json")

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        _slot.value = runCatching { TrailCodec.json.decodeFromString<ProgressSlot>(file(context).readText()) }
            .getOrDefault(ProgressSlot())
    }

    fun received(context: Context, value: PlannedDistance, hikeStartedAtMs: Long?) =
        change(context) { it.received(value, hikeStartedAtMs) }

    fun hikeStarted(context: Context, startedAtMs: Long) = change(context) { it.hikeStarted(startedAtMs) }
    fun hikeAborted(context: Context) = change(context) { it.hikeAborted() }
    fun hikeEnded(context: Context) = change(context) { it.hikeEnded() }
    fun clear(context: Context) = change(context) { it.cleared() }

    /** False if it could not be written. Never throws: recording must not depend on this. */
    @Synchronized
    private fun change(context: Context, transform: (ProgressSlot) -> ProgressSlot): Boolean {
        load(context)
        val next = transform(_slot.value)
        _slot.value = next
        return runCatching { file(context).writeText(TrailCodec.json.encodeToString(next)) }.isSuccess
    }
}
