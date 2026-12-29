package com.trailhead.wear.recording

import com.trailhead.core.recording.Journal
import com.trailhead.core.recording.JournalRecord
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Appends one hike's journal on a background thread. Every record goes straight to the operating
 * system; it is forced to storage when asked, and otherwise about every 30 seconds.
 * A write failure never stops recording: it is remembered in [failed].
 */
class HikeJournal(val file: File) {
    private val writer = Executors.newSingleThreadExecutor()
    private var out: FileOutputStream? = null
    private var lastForcedMs = 0L

    @Volatile var failed = false
        private set

    fun append(record: JournalRecord, force: Boolean = false) {
        if (writer.isShutdown) return
        writer.execute {
            if (failed) return@execute
            try {
                val stream = out ?: run {
                    file.parentFile?.mkdirs()
                    FileOutputStream(file, true).also { out = it }
                }
                stream.write(Journal.line(record))
                val now = System.currentTimeMillis()
                if (force || now - lastForcedMs >= FORCE_INTERVAL_MS) {
                    stream.fd.sync()
                    lastForcedMs = now
                }
            } catch (e: Exception) {
                failed = true
            }
        }
    }

    /** Finishes pending writes. Blocks, so call it off the main thread. */
    fun close() {
        if (writer.isShutdown) return
        writer.execute {
            try {
                out?.fd?.sync()
                out?.close()
            } catch (e: Exception) {
                failed = true
            }
        }
        writer.shutdown()
        if (!writer.awaitTermination(10, TimeUnit.SECONDS)) failed = true
    }

    companion object {
        /** Hikes being recorded or packaged now; recovery must leave their journals alone. */
        val busy: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

        private const val FORCE_INTERVAL_MS = 30_000L
    }
}
