package com.trailhead.app.ui.trails

import android.Manifest
import android.location.Location
import android.location.LocationManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.trailhead.app.routes.RouteRepository
import com.trailhead.app.trails.Found
import com.trailhead.app.trails.LocationHelper
import com.trailhead.app.trails.PlaceFinder
import com.trailhead.app.trails.TrailFinder
import com.trailhead.app.ui.map.MapViewport
import com.trailhead.core.osm.OsmTrail
import com.trailhead.core.osm.OsmTrailKind
import com.trailhead.core.osm.Place
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private sealed interface ListState {
    data object Idle : ListState
    data object Loading : ListState
    data class Ready(val trails: List<OsmTrail>) : ListState
    data class Failed(val message: String) : ListState
}

private sealed interface PlaceState {
    data object Idle : PlaceState
    data object Loading : PlaceState
    data class Ready(val places: List<Place>) : PlaceState
    data class Failed(val message: String) : PlaceState
}

private data class SearchArea(val label: String, val lat: Double, val lon: Double)

private const val SHOWN_AT_FIRST = 8

/**
 * Home tab: search OpenStreetMap trails by name, look for trails near you (or near a place you type), and
 * manage routes and offline maps. Nothing is looked up until you ask, and every lookup can be cancelled.
 */
@Composable
fun TrailsTab(onRouteFollowed: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var query by rememberSaveable { mutableStateOf("") }
    var searchedFor by remember { mutableStateOf("") }
    var search by remember { mutableStateOf<ListState>(ListState.Idle) }
    var nearby by remember { mutableStateOf<ListState>(ListState.Idle) }
    var showAllNearby by remember { mutableStateOf(false) }
    var building by remember { mutableStateOf<String?>(null) }

    // Where to look: a typed place, or (when null) the phone's own location.
    var area by remember { mutableStateOf<SearchArea?>(null) }
    var locationNote by remember { mutableStateOf<String?>(null) }
    var editingPlace by remember { mutableStateOf(false) }
    var placeQuery by rememberSaveable { mutableStateOf("") }
    var places by remember { mutableStateOf<PlaceState>(PlaceState.Idle) }

    var searchJob by remember { mutableStateOf<Job?>(null) }
    var nearbyJob by remember { mutableStateOf<Job?>(null) }
    var followJob by remember { mutableStateOf<Job?>(null) }
    var placeJob by remember { mutableStateOf<Job?>(null) }

    /** The place to look around, and a note on how it was found. Null if there is none. */
    suspend fun center(allowMapFallback: Boolean): Pair<Double, Double>? {
        area?.let {
            locationNote = null
            return it.lat to it.lon
        }
        LocationHelper.current(context)?.let {
            locationNote = describe(it)
            return it.latitude to it.longitude
        }
        if (allowMapFallback) {
            MapViewport.camera?.target?.let {
                locationNote = "Looking near where the Hike map was last open"
                return it.latitude to it.longitude
            }
        }
        locationNote = null
        return null
    }

    fun loadNearby() {
        nearbyJob?.cancel()
        nearbyJob = scope.launch {
            nearby = ListState.Loading
            showAllNearby = false
            val here = center(allowMapFallback = false)
            val result = if (here == null) {
                ListState.Failed("Could not get a location. Turn Location on, or enter a place below to look near it.")
            } else when (val r = TrailFinder.nearby(here.first, here.second)) {
                is Found.Ok -> ListState.Ready(r.value)
                is Found.Failed -> ListState.Failed(r.message)
            }
            ensureActive()
            nearby = result
        }
    }

    fun cancelNearby() {
        nearbyJob?.cancel()
        nearby = ListState.Idle
    }

    fun runSearch(term: String) {
        searchJob?.cancel()
        searchJob = scope.launch {
            searchedFor = term
            search = ListState.Loading
            val here = center(allowMapFallback = true)
            val result = if (here == null) {
                ListState.Failed("Allow location, or enter a place below. Searches look near where you are.")
            } else when (val r = TrailFinder.search(term, here.first, here.second)) {
                is Found.Ok -> ListState.Ready(r.value)
                is Found.Failed -> ListState.Failed(r.message)
            }
            ensureActive()
            search = result
        }
    }

    fun cancelSearch() {
        searchJob?.cancel()
        search = ListState.Idle
    }

    fun follow(trail: OsmTrail) {
        followJob?.cancel()
        followJob = scope.launch {
            building = trail.key
            try {
                when (val built = TrailFinder.buildRoute(trail)) {
                    is Found.Failed -> Toast.makeText(context, built.message, Toast.LENGTH_LONG).show()
                    is Found.Ok -> {
                        RouteRepository.add(context, built.value)
                        val queued = RouteRepository.follow(context, built.value.id)
                        Toast.makeText(
                            context,
                            if (queued) "Following \u201C${trail.name}\u201D. Sent to your watch." else "Following \u201C${trail.name}\u201D.",
                            Toast.LENGTH_SHORT,
                        ).show()
                        onRouteFollowed()
                    }
                }
            } finally {
                building = null
            }
        }
    }

    fun cancelFollow() {
        followJob?.cancel()
        building = null
    }

    fun findPlace() {
        placeJob?.cancel()
        placeJob = scope.launch {
            places = PlaceState.Loading
            val result = when (val r = PlaceFinder.search(placeQuery)) {
                is Found.Ok -> PlaceState.Ready(r.value)
                is Found.Failed -> PlaceState.Failed(r.message)
            }
            ensureActive()
            places = result
        }
    }

    fun choosePlace(place: Place) {
        placeJob?.cancel()
        area = SearchArea(place.name, place.lat, place.lon)
        editingPlace = false
        places = PlaceState.Idle
        search = ListState.Idle
        loadNearby() // picking a place is an explicit request to look there
    }

    fun useMyLocation() {
        area = null
        locationNote = null
        nearby = ListState.Idle
        search = ListState.Idle
    }

    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (LocationHelper.hasPermission(context)) loadNearby()
    }

    fun startNearby() {
        if (area != null || LocationHelper.hasPermission(context)) loadNearby()
        else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("Trails", style = MaterialTheme.typography.headlineSmall) }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Search for a trail by name") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = ""; cancelSearch() }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) runSearch(query) }),
            )
        }

        if (search !is ListState.Idle) {
            item { Text("Results for \u201C$searchedFor\u201D", style = MaterialTheme.typography.titleMedium) }
            item {
                TrailList(
                    state = search,
                    empty = "No trails with those words nearby. Try one word, or a different spelling.",
                    building = building,
                    shownAtFirst = Int.MAX_VALUE,
                    showAll = true,
                    onShowAll = {},
                    onRetry = { runSearch(searchedFor) },
                    onCancelLookup = ::cancelSearch,
                    onFollow = ::follow,
                    onCancelFollow = ::cancelFollow,
                )
            }
        }

        item { Text("Nearby trails", style = MaterialTheme.typography.titleMedium) }

        item {
            SearchAreaCard(
                area = area,
                note = locationNote,
                editing = editingPlace,
                placeQuery = placeQuery,
                places = places,
                onPlaceQuery = { placeQuery = it },
                onFindNearby = ::startNearby,
                onToggleEditing = { editingPlace = !editingPlace },
                onUseMyLocation = ::useMyLocation,
                onFindPlace = ::findPlace,
                onCancelPlace = { placeJob?.cancel(); places = PlaceState.Idle },
                onChoosePlace = ::choosePlace,
            )
        }

        if (nearby !is ListState.Idle) {
            item {
                TrailList(
                    state = nearby,
                    empty = "No named trails found within about 4 miles.",
                    building = building,
                    shownAtFirst = SHOWN_AT_FIRST,
                    showAll = showAllNearby,
                    onShowAll = { showAllNearby = true },
                    onRetry = ::loadNearby,
                    onCancelLookup = ::cancelNearby,
                    onFollow = ::follow,
                    onCancelFollow = ::cancelFollow,
                )
            }
        }

        item { Text("My routes", style = MaterialTheme.typography.titleMedium) }
        item { MyRoutesSection(onFollowed = onRouteFollowed) }

        item { Text("Offline maps", style = MaterialTheme.typography.titleMedium) }
        item { OfflineMapsSection() }

        item {
            Text(
                "Trail data \u00A9 OpenStreetMap contributors. Place search: OpenStreetMap Nominatim. Terrain heights: Copernicus DEM via Open-Meteo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Where trails are looked for, with the option to type a place when the phone cannot say where it is. */
@Composable
private fun SearchAreaCard(
    area: SearchArea?,
    note: String?,
    editing: Boolean,
    placeQuery: String,
    places: PlaceState,
    onPlaceQuery: (String) -> Unit,
    onFindNearby: () -> Unit,
    onToggleEditing: () -> Unit,
    onUseMyLocation: () -> Unit,
    onFindPlace: () -> Unit,
    onCancelPlace: () -> Unit,
    onChoosePlace: (Place) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = if (area == null) "Looking near: your location" else "Looking near: ${area.label}",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = note ?: if (area == null) "Uses GPS, or Wi-Fi and mobile network when there is no GPS signal." else "A place you chose.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onFindNearby) { Text("Find trails nearby") }
                OutlinedButton(onClick = if (area == null) onToggleEditing else onUseMyLocation) {
                    Text(if (area == null) (if (editing) "Close" else "Enter a place") else "Use my location")
                }
            }
            if (editing && area == null) {
                OutlinedTextField(
                    value = placeQuery,
                    onValueChange = onPlaceQuery,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Town, address or park") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onFindPlace() }),
                )
                when (places) {
                    PlaceState.Idle -> Button(onClick = onFindPlace, enabled = placeQuery.isNotBlank()) { Text("Find place") }
                    PlaceState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text("Looking\u2026", modifier = Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onCancelPlace) { Text("Cancel") }
                    }
                    is PlaceState.Failed -> {
                        Text(places.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = onFindPlace, enabled = placeQuery.isNotBlank()) { Text("Try again") }
                    }
                    is PlaceState.Ready -> {
                        if (places.places.isEmpty()) {
                            Text("No place found with that name.", style = MaterialTheme.typography.bodyMedium)
                            Button(onClick = onFindPlace, enabled = placeQuery.isNotBlank()) { Text("Search again") }
                        }
                        places.places.forEachIndexed { index, place ->
                            if (index > 0) HorizontalDivider()
                            Column(Modifier.fillMaxWidth().clickable { onChoosePlace(place) }.padding(vertical = 6.dp)) {
                                Text(place.name, style = MaterialTheme.typography.titleSmall)
                                Text(place.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrailList(
    state: ListState,
    empty: String,
    building: String?,
    shownAtFirst: Int,
    showAll: Boolean,
    onShowAll: () -> Unit,
    onRetry: () -> Unit,
    onCancelLookup: () -> Unit,
    onFollow: (OsmTrail) -> Unit,
    onCancelFollow: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (state) {
                ListState.Idle -> Unit
                ListState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("Looking\u2026", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "OpenStreetMap's free servers can be slow. This can take up to a minute.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(onClick = onCancelLookup) { Text("Cancel") }
                }
                is ListState.Failed -> {
                    Text(state.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = onRetry) { Text("Try again") }
                }
                is ListState.Ready -> {
                    if (state.trails.isEmpty()) Text(empty, style = MaterialTheme.typography.bodyMedium)
                    val shown = if (showAll) state.trails else state.trails.take(shownAtFirst)
                    shown.forEachIndexed { index, trail ->
                        if (index > 0) HorizontalDivider()
                        TrailRow(
                            trail = trail,
                            busy = building == trail.key,
                            anyBusy = building != null,
                            onFollow = { onFollow(trail) },
                            onCancel = onCancelFollow,
                        )
                    }
                    if (!showAll && state.trails.size > shown.size) {
                        OutlinedButton(onClick = onShowAll) { Text("Show ${state.trails.size - shown.size} more") }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrailRow(trail: OsmTrail, busy: Boolean, anyBusy: Boolean, onFollow: () -> Unit, onCancel: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(trail.name, style = MaterialTheme.typography.titleSmall)
            Text(subtitle(trail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (busy) {
            CircularProgressIndicator(Modifier.padding(end = 8.dp).size(22.dp), strokeWidth = 2.dp)
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        } else {
            Button(onClick = onFollow, enabled = !anyBusy) { Text("Follow") }
        }
    }
}

private fun subtitle(trail: OsmTrail): String {
    val away = trail.distanceFromOriginM / 1609.344
    return listOfNotNull(
        if (trail.kind == OsmTrailKind.ROUTE) "Hiking route" else "Trail",
        trail.network,
        trail.ref?.let { "ref $it" },
        trail.lengthKm?.let { String.format(Locale.US, "%.1f mi", it / 1.609344) },
        if (away < 0.1) "right here" else String.format(Locale.US, "%.1f mi away", away),
    ).joinToString("  \u00B7  ")
}

/** How the phone found its position, so a rough Wi-Fi or mobile-network fix is not mistaken for GPS. */
private fun describe(location: Location): String {
    val how = when (location.provider) {
        LocationManager.GPS_PROVIDER -> "GPS"
        LocationManager.NETWORK_PROVIDER -> "Wi-Fi and mobile network"
        else -> "Phone location"
    }
    return "$how, accurate to about ${location.accuracy.roundToInt()} m"
}
