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

    /** Forgets the pending data but keeps its photo files, because a hike now owns them. */
    fun clear() {
        file.delete()
    }

    /** Throws the pending data away together with its photos. */
    fun discard() {
        load().pinPhotos.values.forEach { PhotoStore.delete(appContext, it) }
        file.delete()
    }
}
