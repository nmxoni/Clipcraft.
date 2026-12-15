package com.clipcraft.app.project

import com.clipcraft.app.voice.SynthResult
import com.clipcraft.app.voice.VoiceEngine
import com.clipcraft.app.voice.VoiceError
import com.clipcraft.app.voice.VoiceInfo
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private class BatchFakeEngine(
    var failOnCall: Int = -1,
    var failWith: Exception? = null,
    var durationMs: Long = 1234,
) : VoiceEngine {
    var calls = 0

    override suspend fun listVoices(): List<VoiceInfo> = emptyList()

    override suspend fun synthesizeToFile(
        text: String, voice: VoiceInfo, speed: Float, pitch: Float, out: File,
    ): SynthResult {
        calls++
        val err = failWith
        if (err != null && (failOnCall == -1 || calls == failOnCall)) throw err
        out.parentFile?.mkdirs()
        out.writeText("x")
        return SynthResult(out, durationMs)
    }
}

class ProjectVoicesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private var clock = 0L
    private val voice = VoiceInfo("en-1", "en-1", "en-US")
    private val engine = BatchFakeEngine()
    private val store by lazy { ProjectStore(File(tmp.root, "projects")) }
    private val editor by lazy {
        ProjectEditor(store, File(tmp.root, "images")) { ++clock }
    }
    private val voices by lazy {
        ProjectVoices(editor, engine, File(tmp.root, "audio")) { ++clock }
    }

    @Test
    fun noProjectShowsMessage() {
        voices.makeAll(voice, 1f, 1f)
        assertEquals("Make scenes first.", editor.state.message)
        assertEquals(0, engine.calls)
    }

    @Test
    fun makesVoiceForEveryScene() {
        editor.create("Demo", "One. Two. Three.")
        voices.makeAll(voice, 1f, 1f)
        val p = editor.state.project!!
        assertTrue(p.scenes.all { it.audioPath != null && it.audioMs == 1234L })
        assertEquals(3, engine.calls)
        assertEquals(p, store.load("Demo"))
        assertTrue(editor.state.message.startsWith("Voices ready"))
        assertFalse(editor.state.busy)
    }

    @Test
    fun skipsScenesThatHaveVoice() {
        editor.create("Demo", "One. Two. Three.")
        voices.makeAll(voice, 1f, 1f)
        voices.makeAll(voice, 1f, 1f)
        assertEquals(3, engine.calls)
        assertEquals("All scenes already have voice.", editor.state.message)
    }

    @Test
    fun redoMakesAgainAndDeletesOldFiles() {
        editor.create("Demo", "One. Two.")
        voices.makeAll(voice, 1f, 1f)
        val old = editor.state.project!!.scenes.map { it.audioPath!! }
        voices.makeAll(voice, 1f, 1f, redo = true)
        assertEquals(4, engine.calls)
        assertTrue(old.none { File(it).exists() })
        assertTrue(editor.state.project!!.scenes.all { File(it.audioPath!!).exists() })
    }

    @Test
    fun errorStopsAndKeepsDoneScenes() {
        engine.failOnCall = 2
        engine.failWith = VoiceError.Failed("boom")
        editor.create("Demo", "One. Two. Three.")
        voices.makeAll(voice, 1f, 1f)
        val s = editor.state.project!!.scenes
        assertNotNull(s[0].audioPath)
        assertNull(s[1].audioPath)
        assertNull(s[2].audioPath)
        assertEquals(2, engine.calls)
        assertTrue(editor.state.message.contains("Scene 2"))
        assertTrue(editor.state.message.contains("boom"))
        assertFalse(editor.state.busy)
    }

    @Test
    fun languageMissingShowsVoicePackMessage() {
        engine.failWith = VoiceError.LanguageMissing("hi-IN")
        editor.create("Demo", "नमस्ते।")
        voices.makeAll(voice, 1f, 1f)
        assertTrue(editor.state.message.contains("voice pack", ignoreCase = true))
        assertFalse(editor.state.busy)
    }

    @Test
    fun unexpectedErrorShowsMessageAndClearsBusy() {
        engine.failWith = RuntimeException("oops")
        editor.create("Demo", "One.")
        voices.makeAll(voice, 1f, 1f)
        assertTrue(editor.state.message.contains("oops"))
        assertFalse(editor.state.busy)
    }
}
