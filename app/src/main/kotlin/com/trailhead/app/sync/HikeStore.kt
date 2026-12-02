package com.trailhead.app.sync

import android.content.Context
import com.trailhead.app.photos.PhotoStore
import com.trailhead.core.model.HikeMeta
import com.trailhead.core.model.HikePackage
import com.trailhead.core.model.HikeSummary
import com.trailhead.core.sync.TrailCodec
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.io.File

/**
 * Stores received hikes as plain files in app storage:
 *   hikes/<id>.json          full package (track, pins, telemetry samples)
 *   hikes/<id>.summary.json  small summary so the logbook list loads fast
 *   hikes/<id>.gpx           GPX export, when the watch included one
 * The 3D logbook tab will read these later.
 */
class HikeStore(context: Context) {
    private val appContext = context.applicationContext
    private val dir = File(context.filesDir, "hikes").apply { mkdirs() }
    private val trashDir = File(context.filesDir, "hikes-trash").apply { mkdirs() }

    fun save(pkg: HikePackage) {
        val id = pkg.summary.id
        require(SAFE_ID.matches(id)) { "Unsafe hike id" }
        writeAtomically(File(dir, "$id.json"), TrailCodec.encode(pkg))
        pkg.gpxXml?.let { writeAtomically(File(dir, "$id.gpx"), it.toByteArray()) }
        // The summary is written last, so a hike never shows in the list before its data is complete.
        writeAtomically(File(dir, "$id.summary.json"), TrailCodec.json.encodeToString(pkg.summary).toByteArray())
    }

    fun summaries(): List<HikeSummary> =
        dir.listFiles { f -> f.name.endsWith(SUMMARY_SUFFIX) }
            .orEmpty()
            .mapNotNull { f -> runCatching { TrailCodec.json.decodeFromString<HikeSummary>(f.readText()) }.getOrNull() }
            .sortedByDescending { it.startedAtMs }

    fun load(id: String): HikePackage? {
        if (!SAFE_ID.matches(id)) return null
        val file = File(dir, "$id.json")
        return if (file.exists()) runCatching { TrailCodec.decodePackage(file.readBytes()) }.getOrNull() else null
    }

    /** The user's additions to a hike (photos, phone pins, trail name); empty if there are none. */
    fun loadMeta(id: String): HikeMeta {
        if (!SAFE_ID.matches(id)) return HikeMeta()
        return readMeta(File(dir, "$id$META_SUFFIX"))
    }

    fun saveMeta(id: String, meta: HikeMeta) {
        require(SAFE_ID.matches(id)) { "Unsafe hike id" }
        writeAtomically(File(dir, "$id$META_SUFFIX"), TrailCodec.json.encodeToString(meta).toByteArray())
    }

    fun updateMeta(id: String, change: (HikeMeta) -> HikeMeta) = saveMeta(id, change(loadMeta(id)))

    /** Renames a hike. The list reads titles from the summary file, so that is what changes. */
    fun rename(id: String, title: String): Boolean {
        if (!SAFE_ID.matches(id)) return false
        val file = File(dir, "$id$SUMMARY_SUFFIX")
        val summary = runCatching { TrailCodec.json.decodeFromString<HikeSummary>(file.readText()) }.getOrNull() ?: return false
        writeAtomically(file, TrailCodec.json.encodeToString(summary.copy(title = title.trim())).toByteArray())
        return true
    }

    /** The GPX export for a hike, if the watch included one. */
    fun gpxFile(id: String): File? {
        if (!SAFE_ID.matches(id)) return null
        return File(dir, "$id.gpx").takeIf { it.exists() }
    }

    /**
     * Soft delete: moves a hike's files to a trash folder so the delete can be undone.
     * The summary moves first, so the hike leaves the list immediately.
     */
    fun moveToTrash(id: String): Boolean = moveFiles(id, from = dir, to = trashDir, summaryFirst = true)

    /** Undo for [moveToTrash]. The summary moves last, so the hike reappears only once its data is back. */
    fun restoreFromTrash(id: String): Boolean = moveFiles(id, from = trashDir, to = dir, summaryFirst = false)

    /** Permanently deletes one trashed hike. */
    fun purgeFromTrash(id: String) {
        if (!SAFE_ID.matches(id)) return
        deletePhotos(readMeta(File(trashDir, "$id$META_SUFFIX")))
        FILE_SUFFIXES.forEach { File(trashDir, id + it).delete() }
    }

    /** Permanently deletes everything in the trash. */
    fun purgeAllTrash() {
        trashDir.listFiles().orEmpty()
            .filter { it.name.endsWith(META_SUFFIX) }
            .forEach { deletePhotos(readMeta(it)) }
        trashDir.listFiles().orEmpty().forEach { it.delete() }
    }

    private fun readMeta(file: File): HikeMeta =
        if (!file.exists()) HikeMeta()
        else runCatching { TrailCodec.json.decodeFromString<HikeMeta>(file.readText()) }.getOrDefault(HikeMeta())

    private fun deletePhotos(meta: HikeMeta) {
        (meta.pinPhotos.values + listOfNotNull(meta.trailheadPhoto)).forEach { PhotoStore.delete(appContext, it) }
    }

    private fun moveFiles(id: String, from: File, to: File, summaryFirst: Boolean): Boolean {
        if (!SAFE_ID.matches(id)) return false
        val suffixes = if (summaryFirst) FILE_SUFFIXES else FILE_SUFFIXES.reversed()
        var movedAny = false
        for (suffix in suffixes) {
            val source = File(from, id + suffix)
            if (!source.exists()) continue
            val target = File(to, id + suffix)
            target.delete()
            if (source.renameTo(target)) movedAny = true
        }
        return movedAny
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
        const val META_SUFFIX = ".meta.json"
        /** Summary first: it is what makes a hike visible in the list. */
        val FILE_SUFFIXES = listOf(".summary.json", ".json", ".gpx", ".meta.json")
    }
}
