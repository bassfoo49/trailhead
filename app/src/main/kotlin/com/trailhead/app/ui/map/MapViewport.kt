package com.trailhead.app.ui.map

import com.trailhead.app.maps.MapLayer
import org.maplibre.android.camera.CameraPosition

/**
 * Where the Hike map was looking, kept for as long as the app runs. The map view itself is thrown away
 * whenever the tab is left or the map scrolls off screen, and this is what puts it back where it was.
 */
internal object MapViewport {
    var camera: CameraPosition? = null
    var layer: MapLayer = MapLayer.TOPO

    /** The route the camera last zoomed to, so choosing a route zooms once but panning is left alone. */
    var fittedRouteKey: String? = null

    /** The chosen trail the camera last moved to, so it moves there once and panning is left alone afterwards. */
    var focusedKey: String? = null
}
