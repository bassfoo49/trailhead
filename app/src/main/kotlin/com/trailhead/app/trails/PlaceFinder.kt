package com.trailhead.app.trails

import com.trailhead.core.osm.Place
import com.trailhead.core.osm.PlaceParser
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.net.URLEncoder

/**
 * Turns a typed town, address or park into coordinates with OpenStreetMap's place search (Nominatim),
 * for looking for trails away from where the phone is. One request per search, as its usage policy asks.
 */
object PlaceFinder {
    suspend fun search(text: String): Found<List<Place>> {
        val cleaned = text.trim()
        if (cleaned.length < 3) return Found.Failed("Type a town, address or park name.")
        return try {
            val url = "https://nominatim.openstreetmap.org/search?q=${URLEncoder.encode(cleaned, "UTF-8")}&format=jsonv2&limit=5"
            Found.Ok(PlaceParser.parse(Http.get(url)))
        } catch (e: HttpStatusException) {
            currentCoroutineContext().ensureActive()
            Found.Failed(if (e.code == 429) "The place search is busy. Wait a moment and try again." else "The place search failed (HTTP ${e.code}).")
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            Found.Failed("Could not reach the place search. Check your connection and try again.")
        } catch (e: IllegalArgumentException) {
            Found.Failed("The place search sent something unexpected. Try again in a moment.")
        }
    }
}
