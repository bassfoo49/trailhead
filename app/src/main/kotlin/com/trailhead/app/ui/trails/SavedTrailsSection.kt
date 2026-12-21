package com.trailhead.app.ui.trails

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.trailhead.core.catalog.RegionNames
import com.trailhead.core.catalog.SavedTrail

/** The trails the user saved. Tapping one opens its page; the bin removes it from the list. */
@Composable
fun SavedTrailsCard(items: List<SavedTrail>, onOpen: (SavedTrail) -> Unit, onRemove: (SavedTrail) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            items.forEachIndexed { index, saved ->
                if (index > 0) HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(saved) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(saved.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            RegionNames.label(saved.region),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onRemove(saved) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove ${saved.name} from saved trails")
                    }
                }
            }
        }
    }
}
