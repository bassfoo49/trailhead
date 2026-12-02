package com.trailhead.app.ui.common

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.trailhead.app.photos.PhotoStore
import kotlinx.coroutines.launch

class PhotoPicker internal constructor(private val open: () -> Unit) {
    /** Asks "take a photo or choose one?" and reports the stored file name through the callback. */
    fun launch() = open()
}

/** No permissions needed: the system photo picker and the camera app both hand the picture back. */
@Composable
fun rememberPhotoPicker(onPhoto: (String) -> Unit): PhotoPicker {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onPhoto)
    var showDialog by remember { mutableStateOf(false) }

    fun failed() = Toast.makeText(context, "Could not load that photo", Toast.LENGTH_SHORT).show()

    val library = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { PhotoStore.import(context, uri)?.let(latest) ?: failed() }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        if (taken) scope.launch { PhotoStore.importCapture(context)?.let(latest) ?: failed() }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Add a photo") },
            confirmButton = {
                TextButton(onClick = {
                    showDialog = false
                    try {
                        camera.launch(PhotoStore.captureUri(context))
                    } catch (e: ActivityNotFoundException) {
                        Toast.makeText(context, "No camera app found", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Take photo") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDialog = false
                    library.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text("Choose from library") }
            },
        )
    }
    return remember { PhotoPicker { showDialog = true } }
}

/** Full-size view of a stored photo with replace and remove. */
@Composable
fun PhotoViewerDialog(
    photoName: String,
    onReplace: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
            Column {
                FileImage(
                    name = photoName,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    contentScale = ContentScale.Fit,
                    maxSidePx = 1_600,
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    TextButton(onClick = onReplace) { Text("Replace") }
                    TextButton(onClick = onRemove) { Text("Remove") }
                    Row(Modifier.weight(1f)) {}
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}
