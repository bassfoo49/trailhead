package com.trailhead.core.model

import kotlinx.serialization.Serializable

/**
 * Phone-owned, editable extras for a saved hike. The watch's package is never modified; everything
 * the user adds on the phone (photos, a title, pins captured on the phone) lives here.
 */
@Serializable
data class HikeMeta(
    /** Name of the trail when the hike followed a GPX route that had one. Takes the place of the title. */
    val trailName: String? = null,
    /** While waiting for a hike to arrive: which hike these belong to. */
    val pendingHikeId: String? = null,
    /** File name (in the phone's photo folder) of the trailhead picture. */
    val trailheadPhoto: String? = null,
    /** Pin id -> photo file name, for pins from the watch and from the phone. */
    val pinPhotos: Map<String, String> = emptyMap(),
    /** Pins captured on the phone during the hike; the watch knows nothing about these. */
    val phonePins: List<Waypoint> = emptyList(),
)
