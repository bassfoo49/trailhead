package com.trailhead.app.ui.map

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.trailhead.app.routing.RoutingDatabase
import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.network.PlanDraft
import com.trailhead.core.sync.TrailCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import java.io.File

/** Plan mode's state: shared by the planner inside Trails and the full-screen one. */
internal object PlanSession {
    var draft by mutableStateOf<PlanDraft?>(null)
        private set
    var fullScreen by mutableStateOf(false)

    /** True when opened from a trail page, where there is no smaller map to return to. */
    var fromTrailPage = false
        private set

    /** A trail to start from: drawn faintly and used to place the map. */
    var guide: List<List<GeoPoint>> = emptyList()
        private set
    var camera: CameraPosition? = null

    private var loaded = false

    // One write at a time, so an older plan can never overwrite a newer one.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private fun file(context: Context) = File(context.applicationContext.filesDir, "plan-draft.json")

    fun open(trail: List<List<GeoPoint>> = emptyList()) {
        guide = trail
        camera = null
        fromTrailPage = trail.isNotEmpty()
        fullScreen = fromTrailPage
        RoutingDatabase.setPlanning(true)
    }

    /** Opens a saved route full screen, with the map at its start. */
    fun openForEdit(context: Context, next: PlanDraft) {
        update(context, next)
        guide = emptyList()
        camera = next.plan.points().firstOrNull()?.let {
            CameraPosition.Builder().target(LatLng(it.lat, it.lon)).zoom(13.5).build()
        }
        fromTrailPage = false
        fullScreen = true
        RoutingDatabase.setPlanning(true)
    }

    /** Restores a plan left unsaved when the app process ended. */
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        draft = runCatching { TrailCodec.json.decodeFromString<PlanDraft>(file(context).readText()) }.getOrNull()
    }

    fun update(context: Context, next: PlanDraft?) {
        draft = next
        val target = file(context)
        io.launch {
            runCatching {
                if (next == null) {
                    target.delete()
                } else {
                    val temp = File(target.path + ".tmp")
                    temp.writeText(TrailCodec.json.encodeToString(next))
                    if (!temp.renameTo(target)) error("could not replace the saved plan")
                }
            }
        }
    }
}
