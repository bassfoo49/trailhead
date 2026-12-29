package com.trailhead.core.recording

import com.trailhead.core.gpx.GpxWriter
import com.trailhead.core.model.HikeMeta
import com.trailhead.core.model.HikePackage
import com.trailhead.core.sync.TrailCodec
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.serialization.encodeToString

/** Writes through a temporary file that is forced to storage before it replaces the target. */
object DurableFile {
    fun write(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
        if (!tmp.renameTo(target)) throw IOException("Could not replace ${target.name}")
    }
}

/**
 * Imports a finished hike so that a repeat or an interrupted attempt never overwrites saved data.
 * The summary makes a hike visible; the receipt records that it was imported, even after deletion.
 */
class SafeImport(root: File, private val afterStep: (Step) -> Unit = {}) {
    enum class Step { TRACK, GPX, META, SUMMARY, PENDING, RECEIPT }

    /** IMPORTED: new. FINISHED: an interrupted import was completed. DUPLICATE: nothing changed. */
    enum class Result { IMPORTED, FINISHED, DUPLICATE }

    private val hikes = File(root, "hikes").apply { mkdirs() }
    private val trash = File(root, "hikes-trash").apply { mkdirs() }
    private val receipts = File(root, "hikes-receipts").apply { mkdirs() }

    fun writeReceipt(id: String) {
        require(SAFE_ID.matches(id)) { "Unsafe hike id" }
        DurableFile.write(File(receipts, id), ByteArray(0))
    }

    /** [takePending] removes the pending items that are now stored; fresh is false on a retry. */
    fun import(pkg: HikePackage, pending: HikeMeta, takePending: (saved: HikeMeta, fresh: Boolean) -> Unit): Result {
        val id = pkg.summary.id
        require(SAFE_ID.matches(id)) { "Unsafe hike id" }
        if (File(receipts, id).exists()) return Result.DUPLICATE

        val visible = listOf(hikes, trash).any { File(it, "$id.summary.json").exists() }
        val metaFile = File(hikes, "$id.meta.json")
        val old = readMeta(metaFile)
        if (visible) {
            takePending(old, false)
            writeReceipt(id)
            return Result.FINISHED
        }

        step(Step.TRACK) { DurableFile.write(File(hikes, "$id.json"), TrailCodec.encode(pkg)) }
        step(Step.GPX) {
            val gpx = pkg.gpxXml
                ?: GpxWriter.write(pkg.summary.title, pkg.track, pkg.waypoints, gaps = pkg.gaps)
            DurableFile.write(File(hikes, "$id.gpx"), gpx.toByteArray())
        }
        // What is already on disk wins over what is pending.
        val meta = HikeMeta(
            trailName = old.trailName ?: pending.trailName,
            trailheadPhoto = old.trailheadPhoto ?: pending.trailheadPhoto,
            pinPhotos = pending.pinPhotos + old.pinPhotos,
            phonePins = (old.phonePins + pending.phonePins).distinctBy { it.id },
        )
        step(Step.META) { DurableFile.write(metaFile, TrailCodec.json.encodeToString(meta).toByteArray()) }
        step(Step.SUMMARY) {
            val summary = pkg.summary.copy(title = meta.trailName ?: pkg.summary.title)
            DurableFile.write(File(hikes, "$id.summary.json"), TrailCodec.json.encodeToString(summary).toByteArray())
        }
        step(Step.PENDING) { takePending(meta, true) }
        step(Step.RECEIPT) { writeReceipt(id) }
        return Result.IMPORTED
    }

    private inline fun step(step: Step, work: () -> Unit) {
        work()
        afterStep(step)
    }

    private fun readMeta(file: File): HikeMeta =
        if (!file.exists()) HikeMeta()
        else runCatching { TrailCodec.json.decodeFromString<HikeMeta>(file.readText()) }.getOrDefault(HikeMeta())

    private companion object {
        val SAFE_ID = Regex("[A-Za-z0-9-]{1,64}")
    }
}

fun sha256(bytes: ByteArray): String =
    java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
