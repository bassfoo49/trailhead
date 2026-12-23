package com.trailhead.app.ui.trails

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailhead.app.trails.Found
import com.trailhead.app.trails.SavedTrailsRepository
import com.trailhead.app.trails.TrailDetail
import com.trailhead.app.trails.TrailFinder
import com.trailhead.core.catalog.Connection
import com.trailhead.core.catalog.ContextWindow
import com.trailhead.core.catalog.RegionNames
import com.trailhead.core.catalog.SavedTrailMatching
import com.trailhead.core.catalog.TrailContext
import com.trailhead.core.catalog.TrailPage
import com.trailhead.core.catalog.TrailRecord
import com.trailhead.core.geo.GeoPoint
import kotlinx.coroutines.launch

/**
 * The page for one catalog trail, in the same shape as the Logbook's hike page: a top bar with Back, then cards.
 * Facts, notes about long or scattered or disconnected trails, a sketch, Show on map and Save, and the trails it
 * connects to. Tapping a connecting trail opens its page; Back returns. There is no planning here.
 *
 * [reference] is where "nearest" is measured from (the place searched, or the phone); never the trail's own point.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrailDetailScreen(
    trail: TrailRecord,
    anchor: GeoPoint?,
    reference: GeoPoint?,
    referenceName: String?,
    includeRoads: Boolean,
    onBack: () -> Unit,
    onOpenTrail: (TrailRecord, GeoPoint?) -> Unit,
    onShowOnMap: (TrailRecord) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember(trail.uid, includeRoads) { mutableStateOf<Found<TrailDetail>?>(null) }
    val savedTrails by SavedTrailsRepository.items.collectAsStateWithLifecycle()
    var showAll by rememberSaveable(trail.uid) { mutableStateOf(false) }
    // The context view: how wide it looks (1, 2 or 4 miles), which trail is highlighted, and the view itself.
    var marginIndex by rememberSaveable(trail.uid) { mutableStateOf(0) }
    var focusUid by rememberSaveable(trail.uid) { mutableStateOf<String?>(null) }
    var contextView by remember(trail.uid, includeRoads, marginIndex, anchor, reference) { mutableStateOf<TrailContext?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(trail.uid, includeRoads, reference) {
        result = TrailFinder.detail(context, trail, reference, includeRoads)
    }
    LaunchedEffect(trail.uid, includeRoads, marginIndex, anchor, reference) {
        contextView = TrailFinder.context(context, trail, anchor, reference, ContextWindow.MARGIN_STEPS[marginIndex], includeRoads)
    }
    LaunchedEffect(Unit) { SavedTrailsRepository.load(context) }

    Scaffold(
        topBar = {
            TopAppBar(
                // The trail's name stays in view while scrolling; a long one is cut with an ellipsis (the page shows it in full).
                title = { Text(trail.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        when (val r = result) {
            null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is Found.Failed -> Column(Modifier.padding(padding).padding(16.dp)) {
                Text(r.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            is Found.Ok -> {
                val detail = r.value
                val isSaved = savedTrails.any { SavedTrailMatching.matches(it, trail, detail.catalogVersion) }
                // Items before the context card: title, facts and (when there are any) notes. Used to scroll to it.
                val contextIndex = 2 + if (detail.notes.isNotEmpty()) 1 else 0
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = padding.calculateTopPadding() + 12.dp,
                        bottom = padding.calculateBottomPadding() + 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(trail.name, style = MaterialTheme.typography.headlineSmall)
                            Text(
                                RegionNames.label(trail.region) + "  \u00B7  " + trail.kind.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    item { FactsCard(trail, pieces = detail.geometry?.parts?.size, connections = detail.connections.size) }
                    if (detail.notes.isNotEmpty()) item { NotesCard(detail.notes) }
                    if (detail.geometry != null) {
                        item {
                            TrailContextCard(
                                context = contextView,
                                marginIndex = marginIndex,
                                onMarginChange = { marginIndex = it.coerceIn(0, ContextWindow.MARGIN_STEPS.size - 1) },
                                focusUid = focusUid,
                                onFocusChange = { focusUid = it },
                                outsideConnection = focusUid?.let { id ->
                                    if (contextView == null || contextView?.find(id) != null) null
                                    else detail.connections.firstOrNull { it.other.uid == id }
                                },
                                onOpen = onOpenTrail,
                            )
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onShowOnMap(trail) }, modifier = Modifier.weight(1f)) { Text("Show on map") }
                            OutlinedButton(
                                onClick = { scope.launch { SavedTrailsRepository.toggle(context, trail, detail.catalogVersion) } },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(if (isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(if (isSaved) "Saved" else "Save trail")
                            }
                        }
                    }
                    item { Text("Connects to", style = MaterialTheme.typography.titleMedium) }
                    if (detail.connections.isEmpty()) {
                        item {
                            Text(
                                "This trail does not share a mapped junction with another trail in the catalog.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        item {
                            Text(
                                TrailPage.orderCaption(referenceName),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val shown = if (showAll) detail.connections else detail.connections.take(TrailPage.CONNECTIONS_SHOWN)
                        item {
                            ConnectionsCard(
                                connections = shown,
                                selectedUid = focusUid,
                                // Selecting highlights the trail in the view above and scrolls there; Open page is explicit.
                                onSelect = {
                                    focusUid = it.other.uid
                                    scope.launch { listState.animateScrollToItem(contextIndex) }
                                },
                            )
                        }
                        if (!showAll && detail.connections.size > shown.size) {
                            item {
                                OutlinedButton(onClick = { showAll = true }) { Text("Show all ${detail.connections.size}") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FactsCard(trail: TrailRecord, pieces: Int?, connections: Int) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Fact("Trail network length", TrailPage.lengthLabel(trail.lengthMiles), Modifier.weight(1.5f))
                Fact("Pieces", pieces?.toString() ?: "--", Modifier.weight(1f))
                Fact("Connections", connections.toString(), Modifier.weight(1f))
            }
            Text(
                TrailPage.LENGTH_NOTE,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NotesCard(notes: List<String>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            notes.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun ConnectionsCard(connections: List<Connection>, selectedUid: String?, onSelect: (Connection) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column {
            connections.forEachIndexed { index, connection ->
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                Column(
                    Modifier.fillMaxWidth()
                        .background(if (connection.other.uid == selectedUid) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .clickable { onSelect(connection) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(connection.other.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        TrailPage.connectionLine(connection),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
