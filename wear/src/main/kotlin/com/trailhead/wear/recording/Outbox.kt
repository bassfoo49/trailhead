package com.trailhead.wear.recording

import com.trailhead.core.model.HikePackage
import com.trailhead.core.recording.DurableFile
import com.trailhead.core.recording.Journal
import com.trailhead.core.recording.JournalRecord
import com.trailhead.core.recording.JournalReplay
import com.trailhead.core.sync.TrailCodec
import java.io.File

/** Finished hikes on the watch. They stay until the phone acknowledges them; one backup is kept. */
class Outbox(filesDir: File) {
    private val waiting = File(filesDir, "outbox")
    private val sent = File(filesDir, "outbox-sent")
    private val journals = File(filesDir, "recording")

    fun waiting(): List<File> = waiting.listFiles().orEmpty().filter { it.name.endsWith(SUFFIX) }

    fun add(pkg: HikePackage) = synchronized(LOCK) {
        waiting.mkdirs()
        val id = pkg.summary.id
        DurableFile.write(File(waiting, id + SUFFIX), TrailCodec.encode(pkg))
        // The journal goes only once its complete hike is safe here; otherwise it is set aside.
        val journal = File(journals, "$id.journal")
        if (!pkg.summary.incomplete) journal.delete() else journal.renameTo(File(journals, "$id.kept"))
    }

    fun acknowledge(id: String) = synchronized(LOCK) {
        val file = File(waiting, id + SUFFIX)
        if (file.exists()) {
            sent.mkdirs()
            sent.listFiles().orEmpty().forEach { it.delete() }
            file.renameTo(File(sent, file.name))
        }
    }

    /** Packages hikes that were ended but never reached the outbox. Unfinished ones are left alone. */
    fun recoverFinished() = synchronized(LOCK) {
        journals.listFiles().orEmpty().filter { it.name.endsWith(".journal") }.forEach { file ->
            runCatching {
                if (file.nameWithoutExtension in HikeJournal.busy) return@forEach
                if (File(waiting, file.nameWithoutExtension + SUFFIX).exists()) return@forEach
                val result = JournalReplay.build(Journal.read(file.readBytes()), "Hike")
                if (result is JournalReplay.Result.Built && !result.pkg.summary.incomplete) add(result.pkg)
            }
        }
    }

    /** Interrupted or damaged hikes that can be saved as partial. Run [recoverFinished] first. */
    fun recoverable(title: (startedAtMs: Long) -> String): List<HikePackage> = synchronized(LOCK) {
        journals.listFiles().orEmpty()
            .filter { it.name.endsWith(".journal") && it.nameWithoutExtension !in HikeJournal.busy }
            .mapNotNull { file ->
                runCatching {
                    val contents = Journal.read(file.readBytes())
                    val name = title(contents.header?.startedAtMs ?: 0L)
                    val result = JournalReplay.build(contents, name)
                    if (result == JournalReplay.Result.NothingToKeep) file.delete()
                    (result as? JournalReplay.Result.Built)?.pkg?.takeIf { it.summary.id == file.nameWithoutExtension }
                }.getOrNull()
            }
    }

    /** The newest journal that was never ended and is not in use, if any. */
    fun openJournalId(): String? = synchronized(LOCK) {
        journals.listFiles().orEmpty()
            .filter { it.name.endsWith(".journal") && it.nameWithoutExtension !in HikeJournal.busy }
            .sortedByDescending { it.lastModified() }
            .firstOrNull { file ->
                val contents = runCatching { Journal.read(file.readBytes()) }.getOrNull()
                contents?.header != null && contents.records.none { it is JournalRecord.End }
            }?.nameWithoutExtension
    }

    fun discard(id: String) = synchronized(LOCK) { File(journals, "$id.journal").delete() }

    private companion object {
        const val SUFFIX = ".pkg"
        val LOCK = Any()
    }
}
