package com.clipcraft.app.voice

import java.io.File

data class VoiceInfo(val id: String, val name: String, val languageTag: String)

data class SynthResult(val file: File, val durationMs: Long)

sealed class VoiceError(message: String) : Exception(message) {
    object NotReady : VoiceError("Voice engine is not ready. Tap retry.")
    object EmptyText : VoiceError("Text is empty.")
    data class TooLong(val length: Int, val limit: Int) :
        VoiceError("Text is $length characters. Limit is $limit.")
    data class LanguageMissing(val languageTag: String) :
        VoiceError("Voice for $languageTag is not installed. Install the voice pack in phone Settings, Text-to-speech.")
    data class Failed(val reason: String) : VoiceError(reason)
}

interface VoiceEngine {
    suspend fun listVoices(): List<VoiceInfo>
    suspend fun synthesizeToFile(
        text: String,
        voice: VoiceInfo,
        speed: Float,
        pitch: Float,
        out: File,
    ): SynthResult
}

internal fun validateSpeechText(text: String, limit: Int): String {
    val t = text.trim()
    if (t.isEmpty()) throw VoiceError.EmptyText
    if (t.length > limit) throw VoiceError.TooLong(t.length, limit)
    return t
}
