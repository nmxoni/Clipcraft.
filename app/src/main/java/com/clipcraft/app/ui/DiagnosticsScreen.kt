package com.clipcraft.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.clipcraft.app.voice.VoiceEngine
import com.clipcraft.app.voice.VoiceError
import java.io.File
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

private suspend fun runCheck(
    engine: VoiceEngine,
    dir: File,
    label: String,
    text: String,
    lang: String,
): String {
    return try {
        val voice = engine.listVoices()
            .firstOrNull { it.languageTag.startsWith(lang, ignoreCase = true) }
            ?: return "$label: no '$lang' voice installed"
        val r = engine.synthesizeToFile(text, voice, 1.0f, 1.0f, File(dir, "diag-$lang.wav"))
        "$label: OK ${r.durationMs} ms (${voice.name})"
    } catch (e: VoiceError) {
        "$label: ${e.message}"
    } catch (e: Exception) {
        "$label: error ${e.message}"
    }
}

@Composable
fun DiagnosticsScreen(engine: VoiceEngine, dir: File) {
    var status by remember { mutableStateOf("Tap the button to test voices.") }
    var busy by remember { mutableStateOf(false) }

    Column {
        Button(
            enabled = !busy,
            onClick = {
                busy = true
                status = "Working..."
                val job: suspend () -> Unit = {
                    status = listOf(
                        runCheck(engine, dir, "English", "Hello world", "en"),
                        runCheck(engine, dir, "Hindi", "नमस्ते दोस्तों", "hi"),
                        runCheck(engine, dir, "Mixed", "Hello दोस्तों, welcome back", "hi"),
                    ).joinToString("\n")
                    busy = false
                }
                job.startCoroutine(
                    Continuation<Unit>(EmptyCoroutineContext) { r ->
                        r.exceptionOrNull()?.let {
                            status = "Crash: ${it.message}"
                            busy = false
                        }
                    }
                )
            },
        ) { Text("Test voice") }
        Spacer(Modifier.height(12.dp))
        Text(status)
    }
}
