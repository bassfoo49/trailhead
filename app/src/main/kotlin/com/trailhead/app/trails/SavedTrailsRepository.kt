package com.trailhead.app.trails

import android.content.Context
import com.trailhead.core.catalog.SavedTrail
import com.trailhead.core.catalog.SavedTrailMatching
import com.trailhead.core.catalog.SavedTrailsCodec
import com.trailhead.core.catalog.TrailRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The trails the user saved, kept in a small file in the app's private storage next to the hikes and routes, not in the
 * catalog database (which is rebuilt whenever the catalog changes and must never take saved trails with it).
 */
object SavedTrailsRepository {
    private const val FILE = "saved-trails.json"

    private val _items = MutableStateFlow<List<SavedTrail>>(emptyList())
    val items: StateFlow<List<SavedTrail>> = _items
    private var loaded = false

    suspend fun load(context: Context) = withContext(Dispatchers.IO) {
        if (loaded) return@withContext
        val file = File(context.applicationContext.filesDir, FILE)
        _items.value = if (file.exists()) SavedTrailsCodec.decode(file.readText()) else emptyList()
        loaded = true
    }

    /** Saves the trail, or removes it if it was already saved. Returns true if it is saved afterwards. */
    suspend fun toggle(context: Context, trail: TrailRecord, catalogVersion: String?): Boolean {
        load(context)
        val existing = _items.value.filter { SavedTrailMatching.matches(it, trail, catalogVersion) }
        val next = if (existing.isNotEmpty()) {
            _items.value - existing.toSet()
        } else {
            _items.value + SavedTrailMatching.snapshot(trail, catalogVersion ?: "unknown", System.currentTimeMillis())
        }
        write(context, next)
        return existing.isEmpty()
    }

    suspend fun remove(context: Context, saved: SavedTrail) {
        load(context)
        write(context, _items.value - saved)
    }

    private suspend fun write(context: Context, list: List<SavedTrail>) = withContext(Dispatchers.IO) {
        val dir = context.applicationContext.filesDir
        val temp = File(dir, "$FILE.tmp")
        temp.writeText(SavedTrailsCodec.encode(list))
        // Replace the old file in one step, so a crash mid-write cannot leave half a file behind.
        if (!temp.renameTo(File(dir, FILE))) {
            File(dir, FILE).writeText(temp.readText())
            temp.delete()
        }
        _items.value = list
    }
}
