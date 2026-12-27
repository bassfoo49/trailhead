package com.trailhead.app.ui.trails

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailhead.app.routing.RoutingDatabase
import com.trailhead.app.ui.map.PlanRouteScreen
import com.trailhead.app.ui.map.PlanSession

/** The planner's place at the top of My routes: a button, or the map once opened. */
@Composable
fun PlannerSection() {
    val database by RoutingDatabase.status.collectAsStateWithLifecycle()
    val planning by RoutingDatabase.planning.collectAsStateWithLifecycle()
    when {
        database.installed == null -> Text("To plan routes, import a routing database in Settings.")
        !planning -> Button(enabled = !database.busy, onClick = { PlanSession.open() }) { Text("Plan a route") }
        // Full screen is drawn over the whole app, so only one map exists at a time.
        !PlanSession.fullScreen -> Card(Modifier.fillMaxWidth()) {
            PlanRouteScreen(onClose = { RoutingDatabase.setPlanning(false) }, embedded = true)
        }
    }
}
