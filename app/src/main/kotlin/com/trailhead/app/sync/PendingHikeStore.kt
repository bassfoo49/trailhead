package com.trailhead.app.sync

import android.content.Context
import com.trailhead.app.photos.PhotoStore
import com.trailhead.core.model.HikeMeta
import com.trailhead.core.sync.TrailCodec
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.io.File

/**
 * What the user adds on the phone while a hike is still running (phone pins and photos).
 * It is kept in a file so nothing is lost if the app is closed, and is attached to the hike
 * when the watch's finished package arrives.
 */
class PendingHikeStore(context: Context) {
    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, "pending-hike.json")

    fun load(): HikeMeta =
        if (!file.exists()) HikeMeta()
        else runCatching { TrailCodec.json.decodeFromString<HikeMeta>(file.readText()) }.getOrDefault(HikeMeta())

    fun save(meta: HikeMeta) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(TrailCodec.json.encodeToString(meta))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    /** Drops what a saved hike now owns (photo files stay). A retry leaves the route name alone. */
    fun remove(saved: HikeMeta, fresh: Boolean) {
        val now = load()
        val pinIds = saved.phonePins.map { it.id }.toSet()
        val left = now.copy(
            trailName = if (fresh) null else now.trailName,
            trailheadPhoto = now.trailheadPhoto.takeIf { it != saved.trailheadPhoto },
            phonePins = now.phonePins.filterNot { it.id in pinIds },
            pinPhotos = now.pinPhotos - saved.pinPhotos.keys,
        )
        if (left == HikeMeta()) file.delete() else save(left)
    }

    /** Throws the pending data away together with its photos. */
    fun discard() {
        load().pinPhotos.values.forEach { PhotoStore.delete(appContext, it) }
        file.delete()
    }
}
