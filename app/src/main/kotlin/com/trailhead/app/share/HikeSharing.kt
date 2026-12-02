package com.trailhead.app.share

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.trailhead.app.sync.HikeStore
import com.trailhead.core.model.HikeSummary
import com.trailhead.core.share.ShareFormat

/** Hands hike data to the system share sheet. A picture card for social media can build on this later. */
object HikeSharing {
    fun shareSummary(context: Context, hike: HikeSummary) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, hike.title)
            putExtra(Intent.EXTRA_TEXT, ShareFormat.summaryText(hike))
        }
        context.startActivity(Intent.createChooser(send, "Share hike"))
    }

    /** Shares the hike's GPX file. Returns false if the hike has no GPX. */
    fun shareGpx(context: Context, hike: HikeSummary): Boolean {
        val file = HikeStore(context.applicationContext).gpxFile(hike.id) ?: return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/gpx+xml"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, hike.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Share GPX"))
        return true
    }
}
