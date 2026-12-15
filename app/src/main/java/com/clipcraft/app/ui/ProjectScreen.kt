package com.clipcraft.app.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.clipcraft.app.project.ProjectEditor
import com.clipcraft.app.project.isReadyToExport
import com.clipcraft.app.project.missing
import com.clipcraft.app.project.totalMs
import java.util.Locale

@Composable
private fun Thumb(path: String) {
    val bmp = remember(path) {
        try {
            val o = BitmapFactory.Options().apply { inSampleSize = 8 }
            BitmapFactory.decodeFile(path, o)?.asImageBitmap()
        } catch (e: Exception) {
            null
        }
    }
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            contentScale = ContentScale.Crop,
        )
    } else {
        Text("(no preview)")
    }
}

@Composable
fun ProjectScreen(editor: ProjectEditor, onMakeVoices: (Boolean) -> Unit, onExport: () -> Unit) {
    val context = LocalContext.current
    var state by remember { mutableStateOf(editor.state) }
    var name by remember { mutableStateOf("My video") }
    var text by remember { mutableStateOf("") }
    var pickIndex by remember { mutableStateOf(-1) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val idx = pickIndex
        if (uri != null && idx >= 0) {
            val stream = try {
                context.contentResolver.openInputStream(uri)
            } catch (e: Exception) {
                null
            }
            editor.setImage(idx, stream)
        }
    }

    DisposableEffect(editor) {
        editor.listener = { state = it }
        state = editor.state
        onDispose { editor.listener = null }
    }

    val busy = state.busy
    val project = state.project

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Project", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Project name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Story text") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { editor.create(name, text) }, enabled = !busy) {
                Text("Make scenes")
            }
            OutlinedButton(onClick = { editor.open(name) }, enabled = !busy) {
                Text("Open saved")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onMakeVoices(false) }, enabled = !busy) {
                Text("Make voices")
            }
            OutlinedButton(onClick = { onMakeVoices(true) }, enabled = !busy) {
                Text("Remake voices")
            }
        }
        Button(
            onClick = onExport,
            enabled = !busy && project?.isReadyToExport() == true,
        ) { Text("Export MP4") }
        if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        if (state.message.isNotEmpty()) Text(state.message)

        if (project != null) {
            val secs = "%.1f".format(Locale.US, project.totalMs() / 1000.0)
            Text(
                if (project.isReadyToExport()) {
                    "Ready to export. Total $secs s."
                } else {
                    "Missing: ${project.missing().size} item(s). Total $secs s."
                }
            )
        }

        project?.scenes?.forEach { s ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Scene ${s.index + 1}: ${s.text}", maxLines = 3)
                Text(
                    if (s.audioPath == null) {
                        "No voice yet"
                    } else {
                        "Voice ${"%.1f".format(Locale.US, s.audioMs / 1000.0)} s"
                    }
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = {
                        pickIndex = s.index
                        picker.launch(
                            PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly
                            )
                        )
                    }) { Text(if (s.imagePath == null) "Pick picture" else "Change picture") }
                    val p = s.imagePath
                    if (p != null) Thumb(p) else Text("No picture yet")
                }
            }
        }
    }
}
