package com.trailhead.wear.recording

import com.trailhead.core.model.HikePackage
import com.trailhead.core.recording.DurableFile
import com.trailhead.core.recording.Journal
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
        // A journal is only dropped once its complete hike is safely in the outbox.
        if (!pkg.summary.incomplete) File(journals, "$id.journal").delete()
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
                if (File(waiting, file.nameWithoutExtension + SUFFIX).exists()) return@forEach
                val result = JournalReplay.build(Journal.read(file.readBytes()), "Hike")
                if (result is JournalReplay.Result.Built && !result.pkg.summary.incomplete) add(result.pkg)
            }
        }
    }

    private companion object {
        const val SUFFIX = ".pkg"
        val LOCK = Any()
    }
}
