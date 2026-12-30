package com.trailhead.core.recording

import com.trailhead.core.model.HikeMeta
import com.trailhead.core.sync.TrailCodec
import java.io.File
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

/**
 * Phone additions waiting for their hike to arrive, kept apart by hike ID. The newest hike is in
 * [current]; an earlier one that has not arrived is set aside in its own file. Items from a watch
 * that sends no ID behave as before.
 */
class PendingHikes(private val current: File) {
    fun load(): HikeMeta = read(current)

    fun save(meta: HikeMeta) = DurableFile.write(current, TrailCodec.json.encodeToString(meta).toByteArray())

    /** Makes [id] the current hike. Returns false if it already was. */
    fun bind(id: String): Boolean {
        synchronized(LOCK) {
            if (!SAFE_ID.matches(id)) return false
            val now = load()
            val old = now.pendingHikeId
            if (old == id) return false
            if (old == null) {
                save(now.copy(pendingHikeId = id))
            } else {
                if (now != HikeMeta(pendingHikeId = old)) {
                    DurableFile.write(aside(old), TrailCodec.json.encodeToString(now).toByteArray())
                }
                save(HikeMeta(pendingHikeId = id))
            }
            return true
        }
    }

    /** What is waiting for the hike [id], and nothing that belongs to another one. */
    fun forHike(id: String): HikeMeta {
        synchronized(LOCK) {
            if (aside(id).exists()) return read(aside(id))
            return load().takeIf { it.pendingHikeId == null || it.pendingHikeId == id } ?: HikeMeta()
        }
    }

    /** Drops what the saved hike [id] now owns (photo files stay). A retry leaves the route name alone. */
    fun remove(id: String, saved: HikeMeta, fresh: Boolean) {
        synchronized(LOCK) {
            if (aside(id).exists()) {
                aside(id).delete()
                return
            }
            val now = load()
            if (now.pendingHikeId != null && now.pendingHikeId != id) return
            val pinIds = saved.phonePins.map { it.id }.toSet()
            save(
                now.copy(
                    trailName = if (fresh) null else now.trailName,
                    trailheadPhoto = now.trailheadPhoto.takeIf { it != saved.trailheadPhoto },
                    phonePins = now.phonePins.filterNot { it.id in pinIds },
                    pinPhotos = now.pinPhotos - saved.pinPhotos.keys,
                ),
            )
        }
    }

    private fun aside(id: String) = File(current.parentFile, "pending-$id.json")

    private fun read(file: File): HikeMeta =
        if (!file.exists()) HikeMeta()
        else runCatching { TrailCodec.json.decodeFromString<HikeMeta>(file.readText()) }.getOrDefault(HikeMeta())

    private companion object {
        val LOCK = Any()
        val SAFE_ID = Regex("[A-Za-z0-9-]{1,64}")
    }
}
