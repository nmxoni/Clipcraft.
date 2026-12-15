package com.clipcraft.app.project

import com.clipcraft.app.voice.VoiceEngine
import com.clipcraft.app.voice.VoiceError
import com.clipcraft.app.voice.VoiceInfo
import java.io.File
import java.util.Locale
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

class ProjectVoices(
    private val editor: ProjectEditor,
    private val engine: VoiceEngine,
    private val audioDir: File,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    fun makeAll(voice: VoiceInfo, speed: Float, pitch: Float, redo: Boolean = false) {
        if (editor.state.busy) return
        val p = editor.state.project
        if (p == null) {
            editor.showMessage("Make scenes first.")
            return
        }
        val todo = p.scenes.filter { redo || it.audioPath == null || it.audioMs <= 0L }
        if (todo.isEmpty()) {
            editor.showMessage("All scenes already have voice.")
            return
        }
        editor.setBusy(true, "Making voice 1 of ${todo.size}...")
        val block: suspend () -> Unit = { runAll(todo, voice, speed, pitch) }
        block.startCoroutine(
            Continuation<Unit>(EmptyCoroutineContext) { r ->
                r.exceptionOrNull()?.let {
                    editor.setBusy(false, "Unexpected error: ${it.message}")
                }
            }
        )
    }

    private suspend fun runAll(
        todo: List<SceneItem>,
        voice: VoiceInfo,
        speed: Float,
        pitch: Float,
    ) {
        var made = 0
        for ((n, s) in todo.withIndex()) {
            editor.showMessage("Making voice ${n + 1} of ${todo.size}...")
            val file = File(audioDir, "scene-${s.index}-${now()}.wav")
            try {
                val r = engine.synthesizeToFile(s.text, voice, speed, pitch, file)
                editor.setAudio(s.index, r.file.path, r.durationMs)
                made++
            } catch (e: VoiceError) {
                editor.setBusy(
                    false,
                    "Scene ${s.index + 1}: ${e.message}. $made voice(s) saved.",
                )
                return
            }
        }
        val total = editor.state.project?.totalMs() ?: 0L
        val secs = "%.1f".format(Locale.US, total / 1000.0)
        editor.setBusy(false, "Voices ready: $made scene(s), $secs s total.")
    }
}
