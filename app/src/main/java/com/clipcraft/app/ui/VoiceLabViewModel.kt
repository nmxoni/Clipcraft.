package com.clipcraft.app.ui

import com.clipcraft.app.voice.VoiceEngine
import com.clipcraft.app.voice.VoiceError
import com.clipcraft.app.voice.VoiceInfo
import java.io.File
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

sealed class VoiceLabStatus {
    object Idle : VoiceLabStatus()
    object Working : VoiceLabStatus()
    data class Done(val durationMs: Long, val file: File) : VoiceLabStatus()
    data class Error(val message: String) : VoiceLabStatus()
}

data class VoiceLabState(
    val text: String = "",
    val voices: List<VoiceInfo> = emptyList(),
    val selected: VoiceInfo? = null,
    val speed: Float = 1.0f,
    val pitch: Float = 1.0f,
    val status: VoiceLabStatus = VoiceLabStatus.Idle,
)

class VoiceLabViewModel(
    private val engine: VoiceEngine,
    private val outDir: File,
    private val previewDir: File,
    private val play: (File) -> Unit = {},
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    var state: VoiceLabState = VoiceLabState()
        private set

    var listener: ((VoiceLabState) -> Unit)? = null

    private fun update(s: VoiceLabState) {
        state = s
        listener?.invoke(s)
    }

    private fun launch(block: suspend () -> Unit) {
        block.startCoroutine(
            Continuation<Unit>(EmptyCoroutineContext) { r ->
                r.exceptionOrNull()?.let {
                    update(state.copy(status = VoiceLabStatus.Error("Unexpected error: ${it.message}")))
                }
            }
        )
    }

    private fun isBusy() = state.status is VoiceLabStatus.Working

    fun onTextChange(t: String) = update(state.copy(text = t))

    fun onVoiceSelected(v: VoiceInfo) = update(state.copy(selected = v))

    fun onSpeed(v: Float) = update(state.copy(speed = v.coerceIn(0.5f, 2.0f)))

    fun onPitch(v: Float) = update(state.copy(pitch = v.coerceIn(0.5f, 2.0f)))

    fun loadVoices() {
        if (isBusy()) return
        update(state.copy(status = VoiceLabStatus.Working))
        launch {
            try {
                val voices = engine.listVoices()
                if (voices.isEmpty()) {
                    update(
                        state.copy(
                            voices = voices,
                            status = VoiceLabStatus.Error(
                                "No offline voices found. Install a voice pack in phone Settings, Text-to-speech."
                            ),
                        )
                    )
                } else {
                    val keep = voices.firstOrNull { it.id == state.selected?.id }
                        ?: voices.firstOrNull { it.languageTag.startsWith("en", ignoreCase = true) }
                        ?: voices.first()
                    update(state.copy(voices = voices, selected = keep, status = VoiceLabStatus.Idle))
                }
            } catch (e: VoiceError) {
                update(state.copy(status = VoiceLabStatus.Error(e.message ?: "Voice error")))
            }
        }
    }

    fun preview() = synth(File(previewDir, "preview.wav"), thenPlay = true)

    fun save() = synth(File(outDir, "voice-${now()}.wav"), thenPlay = false)

    private fun synth(file: File, thenPlay: Boolean) {
        val s = state
        if (isBusy()) return
        if (s.text.isBlank()) {
            update(s.copy(status = VoiceLabStatus.Error("Type some text first.")))
            return
        }
        val voice = s.selected
        if (voice == null) {
            update(s.copy(status = VoiceLabStatus.Error("No voice selected. Tap Retry.")))
            return
        }
        update(s.copy(status = VoiceLabStatus.Working))
        launch {
            try {
                val r = engine.synthesizeToFile(s.text, voice, s.speed, s.pitch, file)
                update(state.copy(status = VoiceLabStatus.Done(r.durationMs, r.file)))
                if (thenPlay) play(r.file)
            } catch (e: VoiceError) {
                update(state.copy(status = VoiceLabStatus.Error(e.message ?: "Voice error")))
            }
        }
    }
}
