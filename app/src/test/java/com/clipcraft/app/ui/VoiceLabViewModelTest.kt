package com.clipcraft.app.ui

import com.clipcraft.app.voice.SynthResult
import com.clipcraft.app.voice.VoiceEngine
import com.clipcraft.app.voice.VoiceError
import com.clipcraft.app.voice.VoiceInfo
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeEngine(
    var voices: List<VoiceInfo> = listOf(VoiceInfo("en-1", "en-1", "en-US")),
    var listError: Exception? = null,
    var synthError: Exception? = null,
    var durationMs: Long = 1234,
) : VoiceEngine {
    var synthCalls = 0

    override suspend fun listVoices(): List<VoiceInfo> {
        listError?.let { throw it }
        return voices
    }

    override suspend fun synthesizeToFile(
        text: String, voice: VoiceInfo, speed: Float, pitch: Float, out: File,
    ): SynthResult {
        synthCalls++
        synthError?.let { throw it }
        return SynthResult(out, durationMs)
    }
}

class VoiceLabViewModelTest {

    private fun vm(engine: FakeEngine, played: MutableList<File> = mutableListOf()) =
        VoiceLabViewModel(engine, File("out"), File("cache"), { played.add(it) }, { 42L })

    @Test
    fun blankTextShowsMessageAndMakesNoFile() {
        val engine = FakeEngine()
        val vm = vm(engine)
        vm.loadVoices()
        vm.onTextChange("   ")
        vm.save()
        assertTrue(vm.state.status is VoiceLabStatus.Error)
        assertEquals(0, engine.synthCalls)
    }

    @Test
    fun languageMissingShowsInstallVoiceMessage() {
        val engine = FakeEngine(synthError = VoiceError.LanguageMissing("hi-IN"))
        val vm = vm(engine)
        vm.loadVoices()
        vm.onTextChange("नमस्ते")
        vm.save()
        val msg = (vm.state.status as VoiceLabStatus.Error).message
        assertTrue(msg.contains("voice pack", ignoreCase = true))
    }

    @Test
    fun speedIsClampedTo0_5_2_0() {
        val vm = vm(FakeEngine())
        vm.onSpeed(5f)
        assertEquals(2.0f, vm.state.speed, 0.0001f)
        vm.onSpeed(0.1f)
        assertEquals(0.5f, vm.state.speed, 0.0001f)
    }

    @Test
    fun pitchIsClampedTo0_5_2_0() {
        val vm = vm(FakeEngine())
        vm.onPitch(9f)
        assertEquals(2.0f, vm.state.pitch, 0.0001f)
        vm.onPitch(0f)
        assertEquals(0.5f, vm.state.pitch, 0.0001f)
    }

    @Test
    fun successShowsDuration() {
        val vm = vm(FakeEngine(durationMs = 1234))
        vm.loadVoices()
        vm.onTextChange("Hello world")
        vm.save()
        val st = vm.state.status as VoiceLabStatus.Done
        assertEquals(1234L, st.durationMs)
        assertEquals("voice-42.wav", st.file.name)
    }

    @Test
    fun previewPlaysTheFile() {
        val played = mutableListOf<File>()
        val vm = vm(FakeEngine(), played)
        vm.loadVoices()
        vm.onTextChange("Hello")
        vm.preview()
        assertEquals(1, played.size)
        assertEquals("preview.wav", played[0].name)
    }

    @Test
    fun engineNotReadyShowsErrorAndNoVoices() {
        val vm = vm(FakeEngine(listError = VoiceError.NotReady))
        vm.loadVoices()
        assertTrue(vm.state.status is VoiceLabStatus.Error)
        assertTrue(vm.state.voices.isEmpty())
    }

    @Test
    fun noVoicesShowsInstallMessage() {
        val vm = vm(FakeEngine(voices = emptyList()))
        vm.loadVoices()
        assertTrue(vm.state.status is VoiceLabStatus.Error)
    }

    @Test
    fun englishVoiceIsSelectedByDefault() {
        val vm = vm(FakeEngine(voices = listOf(
            VoiceInfo("hi-1", "hi-1", "hi-IN"),
            VoiceInfo("en-1", "en-1", "en-US"),
        )))
        vm.loadVoices()
        assertEquals("en-1", vm.state.selected?.id)
    }

    @Test
    fun synthesisFailureShowsMessage() {
        val vm = vm(FakeEngine(synthError = VoiceError.Failed("boom")))
        vm.loadVoices()
        vm.onTextChange("Hello")
        vm.save()
        assertEquals("boom", (vm.state.status as VoiceLabStatus.Error).message)
    }
}
