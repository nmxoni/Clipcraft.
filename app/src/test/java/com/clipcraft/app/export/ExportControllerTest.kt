package com.clipcraft.app.export

import com.clipcraft.app.project.Project
import com.clipcraft.app.project.ProjectEditor
import com.clipcraft.app.project.ProjectStore
import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private class FakeVideoEncoder(
    var fail: Exception? = null,
    var progress: Int = -1,
) : VideoEncoder {
    var calls = 0
    var lastOut: File? = null

    override fun encode(
        project: Project,
        timeline: Timeline,
        out: File,
        onProgress: (Int) -> Unit,
    ) {
        calls++
        lastOut = out
        out.parentFile?.mkdirs()
        out.writeText("mp4")
        if (progress >= 0) onProgress(progress)
        fail?.let { throw it }
    }
}

class ExportControllerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private var clock = 0L
    private val encoder = FakeVideoEncoder()
    private val published = mutableListOf<File>()
    private val editor by lazy {
        ProjectEditor(
            ProjectStore(File(tmp.root, "projects")),
            File(tmp.root, "images"),
        ) { ++clock }
    }

    private fun controller(timelineError: Exception? = null) = ExportController(
        editor,
        encoder,
        File(tmp.root, "tmp"),
        publish = { published.add(it); "Movies/ClipCraft/${it.name}" },
        background = { it() },
        main = { it() },
        now = { ++clock },
        timelineOf = {
            if (timelineError != null) throw timelineError
            Timeline(ShortArray(0), listOf(2_000_000L))
        },
    )

    private fun readyProject() {
        editor.create("Demo", "One.")
        editor.setImage(0, ByteArrayInputStream(byteArrayOf(1)))
        editor.setAudio(0, "/a.wav", 2000)
    }

    @Test
    fun noProjectShowsMessage() {
        controller().export()
        assertEquals("Make scenes first.", editor.state.message)
        assertEquals(0, encoder.calls)
    }

    @Test
    fun notReadyProjectIsNotExported() {
        editor.create("Demo", "One.")
        controller().export()
        assertTrue(editor.state.message.startsWith("Not ready"))
        assertEquals(0, encoder.calls)
    }

    @Test
    fun successPublishesFile() {
        readyProject()
        controller().export()
        assertEquals(1, encoder.calls)
        assertEquals(1, published.size)
        assertTrue(published[0].name.endsWith(".mp4"))
        assertTrue(editor.state.message.startsWith("Video saved: Movies/ClipCraft/"))
        assertFalse(editor.state.busy)
    }

    @Test
    fun exportErrorShowsItsMessageAndDeletesFile() {
        readyProject()
        encoder.fail = ExportError("Scene 1: cannot read picture.")
        controller().export()
        assertEquals("Scene 1: cannot read picture.", editor.state.message)
        assertFalse(encoder.lastOut!!.exists())
        assertTrue(published.isEmpty())
        assertFalse(editor.state.busy)
    }

    @Test
    fun unexpectedErrorShowsMessage() {
        readyProject()
        encoder.fail = RuntimeException("boom")
        controller().export()
        assertEquals("Export failed: boom", editor.state.message)
        assertFalse(editor.state.busy)
    }

    @Test
    fun timelineErrorStopsBeforeEncoder() {
        readyProject()
        controller(ExportError("bad voice file")).export()
        assertEquals("bad voice file", editor.state.message)
        assertEquals(0, encoder.calls)
        assertFalse(editor.state.busy)
    }

    @Test
    fun busyEditorIgnoresExport() {
        readyProject()
        editor.setBusy(true, "working")
        controller().export()
        assertEquals(0, encoder.calls)
    }

    @Test
    fun progressIsShown() {
        readyProject()
        encoder.progress = 50
        val msgs = mutableListOf<String>()
        editor.listener = { msgs.add(it.message) }
        controller().export()
        assertTrue(msgs.contains("Exporting 50%..."))
    }
}
