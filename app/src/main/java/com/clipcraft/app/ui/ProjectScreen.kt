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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
    var editIndex by remember { mutableStateOf(-1) }
    var editText by remember { mutableStateOf("") }
    var deleteIndex by remember { mutableStateOf(-1) }
    var volume by remember { mutableStateOf(-1f) }

    val musicPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val stream = try {
                context.contentResolver.openInputStream(uri)
            } catch (e: Exception) {
                null
            }
            editor.setMusic(stream)
        }
    }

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
        if (project != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Switch(
                    checked = project.captionsOn,
                    onCheckedChange = { editor.setCaptions(it) },
                    enabled = !busy,
                )
                Text("Captions on video")
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = { musicPicker.launch("audio/*") }, enabled = !busy) {
                    Text(if (project.musicPath == null) "Add music" else "Change music")
                }
                if (project.musicPath != null) {
                    OutlinedButton(onClick = { editor.clearMusic() }, enabled = !busy) {
                        Text("Remove music")
                    }
                }
            }
            if (project.musicPath != null) {
                val shown = if (volume >= 0f) volume else project.musicVolumePct.toFloat()
                Text("Music volume ${shown.toInt()}%")
                Slider(
                    value = shown,
                    onValueChange = { volume = it },
                    onValueChangeFinished = {
                        if (volume >= 0f) editor.setMusicVolume(volume.toInt())
                        volume = -1f
                    },
                    valueRange = 0f..100f,
                    enabled = !busy,
                )
            }
        }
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        editText = s.text
                        editIndex = s.index
                    }, enabled = !busy) { Text("Edit") }
                    OutlinedButton(
                        onClick = { editor.moveScene(s.index, -1) },
                        enabled = !busy && s.index > 0,
                    ) { Text("Up") }
                    OutlinedButton(
                        onClick = { editor.moveScene(s.index, 1) },
                        enabled = !busy && s.index < (project?.scenes?.size ?: 0) - 1,
                    ) { Text("Down") }
                    OutlinedButton(
                        onClick = { deleteIndex = s.index },
                        enabled = !busy,
                    ) { Text("Delete") }
                }
            }
        }
    }

    if (editIndex >= 0) {
        AlertDialog(
            onDismissRequest = { editIndex = -1 },
            title = { Text("Edit scene ${editIndex + 1}") },
            text = {
                OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    editor.editText(editIndex, editText)
                    editIndex = -1
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editIndex = -1 }) { Text("Cancel") }
            },
        )
    }
    if (deleteIndex >= 0) {
        AlertDialog(
            onDismissRequest = { deleteIndex = -1 },
            title = { Text("Delete scene ${deleteIndex + 1}?") },
            text = { Text("Its picture and voice are removed too.") },
            confirmButton = {
                TextButton(onClick = {
                    editor.deleteScene(deleteIndex)
                    deleteIndex = -1
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteIndex = -1 }) { Text("Cancel") }
            },
        )
    }
}
