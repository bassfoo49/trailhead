package com.trailhead.app.routes

import android.content.Context
import com.trailhead.core.model.RouteSummary
import com.trailhead.core.model.SavedRoute
import com.trailhead.core.sync.TrailCodec
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.io.File

/**
 * Imported routes as plain files:
 *   routes/<id>.json          the route with all its points
 *   routes/<id>.summary.json  small summary, so the list loads without reading every point
 */
class RouteStore(context: Context) {
    private val dir = File(context.filesDir, "routes").apply { mkdirs() }

    fun save(route: SavedRoute) {
        require(SAFE_ID.matches(route.id)) { "Unsafe route id" }
        writeAtomically(File(dir, "${route.id}.json"), TrailCodec.json.encodeToString(route).toByteArray())
        // Written last, so a route never shows in the list before its points are safely on disk.
        writeAtomically(File(dir, "${route.id}$SUMMARY_SUFFIX"), TrailCodec.json.encodeToString(route.summary()).toByteArray())
    }

    fun summaries(): List<RouteSummary> =
        dir.listFiles { f -> f.name.endsWith(SUMMARY_SUFFIX) }
            .orEmpty()
            .mapNotNull { f -> runCatching { TrailCodec.json.decodeFromString<RouteSummary>(f.readText()) }.getOrNull() }
            // Older summaries lack the gap and access flags, so read those routes once more.
            .map { if (it.hasGaps == null || it.planned == null) load(it.id)?.summary() ?: it else it }
            .sortedByDescending { it.importedAtMs }

    fun load(id: String): SavedRoute? {
        if (!SAFE_ID.matches(id)) return null
        val file = File(dir, "$id.json")
        return if (file.exists()) runCatching { TrailCodec.json.decodeFromString<SavedRoute>(file.readText()) }.getOrNull() else null
    }

    fun delete(id: String) {
        if (!SAFE_ID.matches(id)) return
        File(dir, "$id$SUMMARY_SUFFIX").delete() // the summary first, so it leaves the list at once
        File(dir, "$id.json").delete()
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        val tmp = File(dir, target.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    private companion object {
        val SAFE_ID = Regex("[A-Za-z0-9-]{1,64}")
        const val SUMMARY_SUFFIX = ".summary.json"
    }
}
