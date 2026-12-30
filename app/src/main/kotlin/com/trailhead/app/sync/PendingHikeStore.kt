package com.trailhead.app.sync

import android.content.Context
import com.trailhead.app.photos.PhotoStore
import com.trailhead.core.model.HikeMeta
import com.trailhead.core.recording.PendingHikes
import java.io.File

/**
 * What the user adds on the phone while a hike is still running (phone pins and photos).
 * It is kept in a file so nothing is lost if the app is closed, and is attached to the hike
 * when the watch's finished package arrives.
 */
class PendingHikeStore(context: Context) {
    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, "pending-hike.json")

    private val hikes = PendingHikes(file)

    fun load(): HikeMeta = hikes.load()
    fun save(meta: HikeMeta) = hikes.save(meta)
    fun bind(id: String) = hikes.bind(id)
    fun forHike(id: String) = hikes.forHike(id)
    fun remove(id: String, saved: HikeMeta, fresh: Boolean) = hikes.remove(id, saved, fresh)

    /** Throws the pending data away together with its photos. */
    fun discard() {
        load().pinPhotos.values.forEach { PhotoStore.delete(appContext, it) }
        file.delete()
    }
}
