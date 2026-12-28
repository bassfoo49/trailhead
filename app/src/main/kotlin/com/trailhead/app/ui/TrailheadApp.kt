package com.trailhead.app.ui

import androidx.activity.compose.BackHandler
import com.trailhead.app.sync.HikeMarker
import com.trailhead.app.ui.map.PlanSession
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailhead.app.ui.map.PlanRouteScreen
import com.trailhead.app.routing.RoutingDatabase
import com.trailhead.core.live.HikePhase
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.trailhead.app.catalog.TrailCatalogs
import com.trailhead.app.maps.OfflineMaps
import com.trailhead.app.routes.RouteRepository
import com.trailhead.app.sync.PhoneRepository
import com.trailhead.app.ui.hike.HikeTab
import com.trailhead.app.ui.logbook.LogbookTab
import com.trailhead.app.ui.settings.SettingsTab
import com.trailhead.app.ui.trails.TrailsTab

private enum class Tab(val label: String, val icon: ImageVector) {
    TRAILS("Trails", Icons.Default.Explore),
    HIKE("Hike", Icons.Default.Map),
    LOGBOOK("Logbook", Icons.Default.History),
    SETTINGS("Settings", Icons.Default.Settings),
}

/** The four-tab shell. Each tab lives in its own file so screens can be reshuffled independently. */
@Composable
fun TrailheadApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableStateOf(Tab.TRAILS) }

    LaunchedEffect(Unit) {
        TrailCatalogs.start(context) // opens the offline trail catalog (first launch: loads it from the bundled file)
        PhoneRepository.purgeAllDeleted(context) // an unconfirmed delete from a previous run is final now
        PhoneRepository.refreshHikes(context)
        RouteRepository.refresh(context)
        OfflineMaps.ensureBaseMap(context) // downloads the basic map on Wi-Fi if it is not there yet
        PhoneRepository.loadPending(context) // pins and photos added during a hike that was still running
        RoutingDatabase.start(context, hikeActive = PhoneRepository.live.value.phase != HikePhase.NONE || HikeMarker.running(context))
        com.trailhead.app.sync.PackageInbox.retryWaiting(context)
    }

    val planning by RoutingDatabase.planning.collectAsStateWithLifecycle()

    // Back goes to the home tab, then leaves the app. The home tab is Hike while a hike is running. Leaving does not
    // stop the watch. Declared before the tabs so that anything open inside a tab gets Back first.
    val live by PhoneRepository.live.collectAsStateWithLifecycle()
    val hiking = live.phase == HikePhase.ACTIVE || (live.phase == HikePhase.NONE && HikeMarker.running(context))
    val home = if (hiking) Tab.HIKE else Tab.TRAILS
    BackHandler(enabled = tab != home) { tab = home }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        Surface(Modifier.fillMaxSize().padding(padding)) {
            Box(Modifier.fillMaxSize()) {
                when (tab) {
                    Tab.TRAILS -> TrailsTab(onRouteFollowed = { tab = Tab.HIKE }, onShowOnMap = { tab = Tab.HIKE })
                    Tab.HIKE -> HikeTab(onOpenTrails = { tab = Tab.TRAILS }, onOpenLogbook = { tab = Tab.LOGBOOK })
                    Tab.LOGBOOK -> LogbookTab(snackbar, scope)
                    Tab.SETTINGS -> SettingsTab()
                }
            }
        }
    }
    // Drawn over the app, so the page underneath is still there when planning closes.
    if (planning && PlanSession.fullScreen) PlanRouteScreen(onClose = { RoutingDatabase.setPlanning(false) })
}
