package com.clipcraft.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
fun VoiceLabScreen(vm: VoiceLabViewModel) {
    var state by remember { mutableStateOf(vm.state) }
    var menuOpen by remember { mutableStateOf(false) }

    DisposableEffect(vm) {
        vm.listener = { state = it }
        state = vm.state
        if (vm.state.voices.isEmpty()) vm.loadVoices()
        onDispose { vm.listener = null }
    }

    val busy = state.status is VoiceLabStatus.Working

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Voice Lab", style = MaterialTheme.typography.titleLarge)

        OutlinedTextField(
            value = state.text,
            onValueChange = vm::onTextChange,
            label = { Text("Text (English, Hindi or mixed)") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )

        Box {
            OutlinedButton(
                onClick = { menuOpen = true },
                enabled = state.voices.isNotEmpty() && !busy,
            ) { Text(state.selected?.name ?: "No voice") }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                state.voices.forEach { v ->
                    DropdownMenuItem(
                        text = { Text("${v.name} (${v.languageTag})") },
                        onClick = {
                            vm.onVoiceSelected(v)
                            menuOpen = false
                        },
                    )
                }
            }
        }

        state.selected?.let { Text("Language: ${it.languageTag}") }

        Text("Speed: ${"%.2f".format(Locale.US, state.speed)}")
        Slider(value = state.speed, onValueChange = vm::onSpeed, valueRange = 0.5f..2.0f)

        Text("Pitch: ${"%.2f".format(Locale.US, state.pitch)}")
        Slider(value = state.pitch, onValueChange = vm::onPitch, valueRange = 0.5f..2.0f)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = vm::preview, enabled = !busy) { Text("Preview") }
            OutlinedButton(onClick = vm::save, enabled = !busy) { Text("Save") }
            if (state.voices.isEmpty()) {
                OutlinedButton(onClick = vm::loadVoices, enabled = !busy) { Text("Retry") }
            }
        }

        if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        val line = when (val st = state.status) {
            is VoiceLabStatus.Idle -> "Ready"
            is VoiceLabStatus.Working -> "Working..."
            is VoiceLabStatus.Done ->
                "Done: ${"%.1f".format(Locale.US, st.durationMs / 1000.0)} s (${st.file.name})"
            is VoiceLabStatus.Error -> st.message
        }
        Text(line)
    }
}
