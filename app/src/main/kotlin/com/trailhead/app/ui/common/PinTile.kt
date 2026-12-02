package com.trailhead.app.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.trailhead.core.model.Waypoint

/**
 * A pin in a list. Without a photo it shows a "+" to add one; with a photo it shows a thumbnail
 * and tapping the tile opens the photo.
 */
@Composable
fun PinTile(
    pin: Waypoint,
    photoName: String?,
    onAddPhoto: () -> Unit,
    onOpenPhoto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tapToView = if (photoName != null) Modifier.clickable(onClick = onOpenPhoto) else Modifier
    Card(modifier.fillMaxWidth().then(tapToView)) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(pin.label, style = MaterialTheme.typography.titleSmall)
                Text(Fmt.coordinates(pin.latitude, pin.longitude), style = MaterialTheme.typography.bodySmall)
                Text(Fmt.time(pin.timestampMs), style = MaterialTheme.typography.bodySmall)
            }
            if (photoName != null) {
                FileImage(photoName, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)), maxSidePx = 300)
            } else {
                IconButton(onClick = onAddPhoto) { Icon(Icons.Default.AddAPhoto, contentDescription = "Add photo") }
            }
        }
    }
}
