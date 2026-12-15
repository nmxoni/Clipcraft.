package com.clipcraft.app.voice

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/** Call from the main thread, one request at a time. */
class AndroidVoiceEngine(context: Context) : VoiceEngine {

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private val pending = ConcurrentHashMap<String, Continuation<String?>>()

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {}
        override fun onDone(utteranceId: String?) = finish(utteranceId, null)

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = finish(utteranceId, "Synthesis error")

        override fun onError(utteranceId: String?, errorCode: Int) =
            finish(utteranceId, "Synthesis error code $errorCode")

        override fun onStop(utteranceId: String?, interrupted: Boolean) =
            finish(utteranceId, "Synthesis stopped")
    }

    private fun finish(id: String?, error: String?) {
        val c = id?.let { pending.remove(it) } ?: return
        main.post { c.resume(error) }
    }

    private suspend fun ensureReady(): TextToSpeech {
        tts?.let { return it }
        return suspendCoroutine { cont ->
            val done = AtomicBoolean(false)
            var created: TextToSpeech? = null
            val timeout = Runnable {
                if (done.compareAndSet(false, true)) {
                    created?.shutdown()
                    cont.resumeWith(Result.failure(VoiceError.NotReady))
                }
            }
            main.postDelayed(timeout, INIT_TIMEOUT_MS)
            created = TextToSpeech(appContext) { status ->
                main.post {
                    if (done.compareAndSet(false, true)) {
                        main.removeCallbacks(timeout)
                        val t = created
                        if (status == TextToSpeech.SUCCESS && t != null) {
                            t.setOnUtteranceProgressListener(listener)
                            tts = t
                            cont.resume(t)
                        } else {
                            t?.shutdown()
                            cont.resumeWith(Result.failure(VoiceError.NotReady))
                        }
                    }
                }
            }
        }
    }

    override suspend fun listVoices(): List<VoiceInfo> {
        val t = ensureReady()
        val voices = runCatching { t.voices }.getOrNull() ?: return emptyList()
        return voices
            .filter { v ->
                !v.isNetworkConnectionRequired &&
                    !(v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) ?: false)
            }
            .map { VoiceInfo(it.name, it.name, it.locale.toLanguageTag()) }
            .sortedWith(compareBy({ it.languageTag }, { it.name }))
    }

    override suspend fun synthesizeToFile(
        text: String,
        voice: VoiceInfo,
        speed: Float,
        pitch: Float,
        out: File,
    ): SynthResult {
        val clean = validateSpeechText(text, TextToSpeech.getMaxSpeechInputLength())
        val t = ensureReady()

        val target = runCatching { t.voices }.getOrNull()?.firstOrNull { it.name == voice.id }
            ?: throw VoiceError.Failed("Voice not found: ${voice.name}")
        if (t.isLanguageAvailable(target.locale) < TextToSpeech.LANG_AVAILABLE) {
            throw VoiceError.LanguageMissing(voice.languageTag)
        }
        if (t.setVoice(target) != TextToSpeech.SUCCESS) {
            throw VoiceError.Failed("Could not select voice ${voice.name}")
        }
        t.setSpeechRate(speed.coerceIn(0.5f, 2.0f))
        t.setPitch(pitch.coerceIn(0.5f, 2.0f))

        out.parentFile?.mkdirs()
        if (out.exists()) out.delete()

        val id = UUID.randomUUID().toString()
        val error: String? = suspendCoroutine { cont ->
            pending[id] = cont
            val rc = t.synthesizeToFile(clean, Bundle(), out, id)
            if (rc != TextToSpeech.SUCCESS) {
                pending.remove(id)?.resume("Engine refused the request")
            } else {
                main.postDelayed({ pending.remove(id)?.resume("Timed out") }, SYNTH_TIMEOUT_MS)
            }
        }
        if (error != null) {
            out.delete()
            throw VoiceError.Failed(error)
        }
        return SynthResult(out, readDurationMs(out))
    }

    private fun readDurationMs(file: File): Long {
        if (!file.exists() || file.length() == 0L) {
            throw VoiceError.Failed("Voice engine made an empty file.")
        }
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.absolutePath)
            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            if (ms <= 0L) throw VoiceError.Failed("Audio file has no length.")
            return ms
        } catch (e: VoiceError) {
            throw e
        } catch (e: Exception) {
            throw VoiceError.Failed("Cannot read audio file: ${e.message}")
        } finally {
            r.release()
        }
    }

    fun close() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        pending.clear()
    }

    private companion object {
        const val INIT_TIMEOUT_MS = 10_000L
        const val SYNTH_TIMEOUT_MS = 60_000L
    }
}
