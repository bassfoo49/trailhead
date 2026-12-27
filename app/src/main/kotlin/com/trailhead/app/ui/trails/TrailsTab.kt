package com.trailhead.app.ui.trails

import com.trailhead.app.ui.map.PlanSession
import com.trailhead.app.routing.RoutingDatabase
import android.Manifest
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailhead.app.catalog.CatalogState
import com.trailhead.app.catalog.TrailCatalogs
import com.trailhead.app.trails.Found
import com.trailhead.app.trails.LocationHelper
import com.trailhead.app.trails.PlaceFinder
import com.trailhead.app.trails.SavedTrailsRepository
import com.trailhead.app.trails.TrailFinder
import com.trailhead.app.ui.map.MapFocus
import com.trailhead.app.ui.map.MapViewport
import com.trailhead.core.catalog.MatchMode
import com.trailhead.core.catalog.SavedTrail
import com.trailhead.core.catalog.TrailClusters
import com.trailhead.core.catalog.TrailHit
import com.trailhead.core.catalog.TrailRecord
import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.osm.Place
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private sealed interface ResultsState {
    data object Idle : ResultsState
    data object Loading : ResultsState
    data class Ready(val hits: List<TrailHit>, val banner: String?) : ResultsState
    data class Failed(val message: String) : ResultsState
}

private sealed interface PlaceState {
    data object Idle : PlaceState
    data object Loading : PlaceState
    data class Ready(val places: List<Place>) : PlaceState
    data class Failed(val message: String) : PlaceState
}

private data class SearchArea(val label: String, val lat: Double, val lon: Double)

/** A trail page on the back stack, with the junction it was opened through (null when opened from a list). */
private data class PageEntry(val trail: TrailRecord, val anchor: GeoPoint?)

/** Results shown at first, and added by each Show more. */
private const val PAGE_SIZE = 5

/**
 * Home tab. Three ways to find a trail, all answered by the offline catalog on the phone:
 *  - trails near you (GPS, or Wi-Fi and mobile network when there is no GPS signal),
 *  - trails near a place you type (the place is turned into coordinates; the trails still come from the catalog),
 *  - a trail by name (partial words and small typos are fine).
 * Tapping a trail opens its details; the route can be followed once the catalog has its line.
 */
@Composable
fun TrailsTab(onRouteFollowed: () -> Unit, onShowOnMap: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val catalogState by TrailCatalogs.state.collectAsStateWithLifecycle()
    val savedTrails by SavedTrailsRepository.items.collectAsStateWithLifecycle()

    var query by rememberSaveable { mutableStateOf("") }
    var searchedFor by remember { mutableStateOf("") }
    var nameResults by remember { mutableStateOf<ResultsState>(ResultsState.Idle) }
    var nearby by remember { mutableStateOf<ResultsState>(ResultsState.Idle) }
    var shownName by remember { mutableStateOf(PAGE_SIZE) }
    var shownNearby by remember { mutableStateOf(PAGE_SIZE) }
    var includeRoads by rememberSaveable { mutableStateOf(false) }
    // The trail pages open on top of one another (a trail, then one it connects to, ...); Back pops them.
    var pageStack by remember { mutableStateOf<List<PageEntry>>(emptyList()) }

    // Where to look: a typed place, or (when null) the phone's own location.
    var area by remember { mutableStateOf<SearchArea?>(null) }
    var locationNote by remember { mutableStateOf<String?>(null) }
    var editingPlace by remember { mutableStateOf(false) }
    var placeQuery by rememberSaveable { mutableStateOf("") }
    var places by remember { mutableStateOf<PlaceState>(PlaceState.Idle) }

    var nameJob by remember { mutableStateOf<Job?>(null) }
    var nearbyJob by remember { mutableStateOf<Job?>(null) }
    var placeJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(Unit) {
        TrailCatalogs.start(context)
        SavedTrailsRepository.load(context)
    }

    /** The place to look around, and a note on how it was found. Null if there is none. */
    suspend fun center(): Pair<Double, Double>? {
        area?.let {
            locationNote = null
            return it.lat to it.lon
        }
        LocationHelper.current(context)?.let {
            locationNote = describe(it)
            return it.latitude to it.longitude
        }
        locationNote = null
        return null
    }

    /** Where a name search measures distances from, without waiting for a fix: the chosen place, the phone, or the map. */
    fun nameSearchOrigin(): GeoPoint? {
        area?.let { return GeoPoint(it.lat, it.lon) }
        LocationHelper.lastKnown(context)?.let { return GeoPoint(it.latitude, it.longitude) }
        return MapViewport.camera?.target?.let { GeoPoint(it.latitude, it.longitude) }
    }

    fun runNameSearch(text: String) {
        nameJob?.cancel()
        nameJob = scope.launch {
            searchedFor = text
            nameResults = ResultsState.Loading
            shownName = PAGE_SIZE
            val result = when (val r = TrailFinder.byName(context, text, nameSearchOrigin(), includeRoads)) {
                is Found.Ok -> ResultsState.Ready(
                    r.value.hits,
                    when (r.value.mode) {
                        MatchMode.EXACT -> null
                        MatchMode.FUZZY -> "Showing trails with similar spellings."
                        MatchMode.PARTIAL -> "No trail matches every word. Showing the closest matches."
                    },
                )
                is Found.Failed -> ResultsState.Failed(r.message)
            }
            ensureActive()
            nameResults = result
        }
    }

    fun loadNearby() {
        nearbyJob?.cancel()
        nearbyJob = scope.launch {
            nearby = ResultsState.Loading
            shownNearby = PAGE_SIZE
            val here = center()
            val result = if (here == null) {
                ResultsState.Failed("Could not get a location. Turn Location on, or enter a place below to look near it.")
            } else when (val r = TrailFinder.nearby(context, here.first, here.second, includeRoads)) {
                is Found.Ok -> ResultsState.Ready(
                    r.value.hits,
                    if (r.value.covered) null else "This area is not in the offline catalog yet. ${r.value.coverageText}",
                )
                is Found.Failed -> ResultsState.Failed(r.message)
            }
            ensureActive()
            nearby = result
        }
    }

    fun cancelNearby() {
        nearbyJob?.cancel()
        nearby = ResultsState.Idle
    }

    /** Draws the trail's real lines on the Hike map and switches to it. */
    fun showOnMap(trail: TrailRecord, focus: GeoPoint?) {
        val requestedAt = SystemClock.elapsedRealtime()
        scope.launch {
            // The lines come from the local catalog; if it has none, the map shows a dot at the trail's search point.
            val geometry = TrailFinder.previewGeometry(context, trail.uid)
            MapFocus.show(
                MapFocus.Focus(
                    key = "${trail.uid}@$requestedAt",
                    label = trail.name,
                    lat = trail.lat,
                    lon = trail.lon,
                    lines = geometry?.parts.orEmpty(),
                    // A trail used in several places zooms to the one the user is looking at.
                    fit = geometry?.let { TrailClusters.mapFit(trail, it.parts, it.fit, focus) },
                    requestedAtMs = requestedAt,
                )
            )
            onShowOnMap()
        }
    }

    fun openTrail(trail: TrailRecord, anchor: GeoPoint? = null) {
        if (pageStack.lastOrNull()?.trail?.uid != trail.uid) pageStack = pageStack + PageEntry(trail, anchor)
    }

    /** Where a trail page measures "nearest" from: the place searched, else the phone. Never the trail's own point. */
    fun pageReference(): Pair<GeoPoint, String>? {
        area?.let { return GeoPoint(it.lat, it.lon) to it.label }
        LocationHelper.lastKnown(context)?.let { return GeoPoint(it.latitude, it.longitude) to "your location" }
        return null
    }

    fun openSaved(saved: SavedTrail) {
        scope.launch {
            val trail = TrailFinder.resolveSaved(context, saved)
            if (trail == null) {
                Toast.makeText(context, "\u201C${saved.name}\u201D is not in this version of the catalog.", Toast.LENGTH_LONG).show()
            } else {
                openTrail(trail)
            }
        }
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
        loadNearby() // picking a place is an explicit request to look there
    }

    fun useMyLocation() {
        area = null
        locationNote = null
        nearby = ResultsState.Idle
    }

    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (LocationHelper.hasPermission(context)) loadNearby()
    }

    fun startNearby() {
        if (area != null || LocationHelper.hasPermission(context)) loadNearby()
        else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    val page = pageStack.lastOrNull()
    if (page != null) {
        val reference = pageReference()
        // A full-screen planner opened from this page is on top of it and takes Back first.
        val planning by RoutingDatabase.planning.collectAsStateWithLifecycle()
        BackHandler(enabled = !(planning && PlanSession.fullScreen)) { pageStack = pageStack.dropLast(1) }
        TrailDetailScreen(
            trail = page.trail,
            anchor = page.anchor,
            reference = reference?.first,
            referenceName = reference?.second,
            includeRoads = includeRoads,
            onBack = { pageStack = pageStack.dropLast(1) },
            onOpenTrail = { trail, anchor -> openTrail(trail, anchor) },
            onShowOnMap = { showOnMap(it, page.anchor ?: reference?.first) },
        )
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("Trails", style = MaterialTheme.typography.headlineSmall) }

        // Only shown while preparing or after a failure. The ready line is under Settings, About.
        if (catalogState is CatalogState.Preparing || catalogState is CatalogState.Failed) {
            item { CatalogStatus(catalogState, onRetry = { TrailCatalogs.retry(context) }) }
        }

        item { PlannerSection() }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Search trails by name") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = ""; nameJob?.cancel(); nameResults = ResultsState.Idle }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) runNameSearch(query) }),
            )
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = includeRoads,
                    onCheckedChange = {
                        includeRoads = it
                        if (nameResults !is ResultsState.Idle && searchedFor.isNotBlank()) runNameSearch(searchedFor)
                        if (nearby !is ResultsState.Idle) loadNearby()
                    },
                )
                Text(
                    "Include forest roads, streets and city walkways",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        }

        if (nameResults !is ResultsState.Idle) {
            item { Text("Results for \u201C$searchedFor\u201D", style = MaterialTheme.typography.titleMedium) }
            item {
                ResultsCard(
                    state = nameResults,
                    empty = "No trails match. Try fewer letters or another spelling.",
                    shownCount = shownName,
                    onShowMore = { shownName += PAGE_SIZE },
                    // The typed name stays in the box.
                    onClear = { nameJob?.cancel(); nameResults = ResultsState.Idle },
                    onRetry = { runNameSearch(searchedFor) },
                    onCancel = { nameJob?.cancel(); nameResults = ResultsState.Idle },
                    onOpen = { openTrail(it.trail) },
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

        if (nearby !is ResultsState.Idle) {
            item {
                ResultsCard(
                    state = nearby,
                    empty = "No trails within ${TrailFinder.RADIUS_MILES.toInt()} miles of here in the catalog.",
                    shownCount = shownNearby,
                    onShowMore = { shownNearby += PAGE_SIZE },
                    onClear = { cancelNearby() },
                    onRetry = ::loadNearby,
                    onCancel = ::cancelNearby,
                    onOpen = { openTrail(it.trail) },
                )
            }
        }

        if (savedTrails.isNotEmpty()) {
            item { Text("Saved trails", style = MaterialTheme.typography.titleMedium) }
            item {
                SavedTrailsCard(
                    items = savedTrails,
                    onOpen = { openSaved(it) },
                    onRemove = { scope.launch { SavedTrailsRepository.remove(context, it) } },
                )
            }
        }

        item { Text("My routes", style = MaterialTheme.typography.titleMedium) }
        item { MyRoutesSection(onFollowed = onRouteFollowed) }

        item { Text("Offline maps", style = MaterialTheme.typography.titleMedium) }
        item { OfflineMapsSection() }

        item { Text("Routing database", style = MaterialTheme.typography.titleMedium) }
        item { RoutingDatabaseSection() }
    }
}

/** Shown while the catalog is first loaded (a few seconds, once), and if that goes wrong. */
@Composable
private fun CatalogStatus(state: CatalogState, onRetry: () -> Unit) {
    when (state) {
        CatalogState.Idle -> Unit
        is CatalogState.Preparing -> Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Preparing the offline trail catalog", style = MaterialTheme.typography.titleSmall)
                LinearProgressIndicator(progress = { state.fraction }, modifier = Modifier.fillMaxWidth())
                Text(
                    state.message + " This only happens the first time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        is CatalogState.Failed -> Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("The trail catalog could not be prepared.", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                Text(state.message, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = onRetry) { Text("Try again") }
            }
        }
        is CatalogState.Ready -> Unit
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
private fun ResultsCard(
    state: ResultsState,
    empty: String,
    shownCount: Int,
    onShowMore: () -> Unit,
    onClear: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onOpen: (TrailHit) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (state) {
                ResultsState.Idle -> Unit
                ResultsState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text("Looking\u2026", modifier = Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = onCancel) { Text("Cancel") }
                }
                is ResultsState.Failed -> {
                    Text(state.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = onRetry) { Text("Try again") }
                }
                is ResultsState.Ready -> {
                    state.banner?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (state.hits.isEmpty()) Text(empty, style = MaterialTheme.typography.bodyMedium)
                    val shown = state.hits.take(shownCount)
                    shown.forEachIndexed { index, hit ->
                        if (index > 0) HorizontalDivider()
                        HitRow(hit, onClick = { onOpen(hit) })
                    }
                    val remaining = state.hits.size - shown.size
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (remaining > 0) {
                            OutlinedButton(onClick = onShowMore) { Text("Show ${minOf(PAGE_SIZE, remaining)} more") }
                        }
                        TextButton(onClick = onClear) { Text("Clear") }
                    }
                }
            }
        }
    }
}

@Composable
private fun HitRow(hit: TrailHit, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(hit.trail.name, style = MaterialTheme.typography.titleSmall)
        Text(subtitle(hit), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun subtitle(hit: TrailHit): String = listOfNotNull(
    hit.distanceMiles?.let { if (it < 0.1) "right here" else String.format(Locale.US, "%.1f mi away", it) },
    "${lengthText(hit.trail.lengthMiles)} long",
    hit.trail.kind.label + if (hit.trail.hiking) "" else ", road or street",
).joinToString("  \u00B7  ")

private fun lengthText(miles: Double): String = when {
    miles < 0.1 -> "under 0.1 mi"
    miles < 10.0 -> String.format(Locale.US, "%.1f mi", miles)
    else -> String.format(Locale.US, "%.0f mi", miles)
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
