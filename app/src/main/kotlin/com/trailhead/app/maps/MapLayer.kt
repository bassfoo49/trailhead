package com.trailhead.app.maps

/**
 * Base maps, both from the US Geological Survey's National Map tile services (public domain, US coverage).
 * Zoom: MapLibre zooms are for 512-pixel tiles, so these 256-pixel raster tiles are fetched one level
 * deeper, up to zoom 16 where the services stop.
 */
enum class MapLayer(
    val label: String,
    /** File name of the style in the app's assets (and of the copy served to the downloader). */
    val assetName: String,
    /** Rough average download size of one tile, for estimating a pack before it is downloaded. */
    val averageTileBytes: Long,
) {
    TOPO("Topo", "usgs_topo.json", 30_000L),
    SATELLITE("Satellite", "usgs_imagery.json", 50_000L),
    ;

    /** What the map itself loads. */
    val styleUri: String get() = "asset://$assetName"
}
