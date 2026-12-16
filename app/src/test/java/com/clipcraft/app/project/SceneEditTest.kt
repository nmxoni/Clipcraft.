package com.clipcraft.app.project

import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SceneEditTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private var clock = 0L

    private fun store() = ProjectStore(File(tmp.root, "projects"))

    private fun editor(s: ProjectStore = store()) =
        ProjectEditor(s, File(tmp.root, "images")) { ++clock }

    private fun p3() = Project(
        "P",
        listOf(
            SceneItem(0, "a", "/i0", "/a0", 1000),
            SceneItem(1, "b", "/i1", "/a1", 2000),
            SceneItem(2, "c", "/i2", "/a2", 3000),
        ),
    )

    /** Editor with 3 scenes, each with a real picture file and a real audio file. */
    private fun fullEditor(s: ProjectStore = store()): ProjectEditor {
        val e = editor(s)
        e.create("D", "One. Two. Three.")
        for (i in 0..2) {
            e.setImage(i, ByteArrayInputStream(byteArrayOf(i.toByte(), 9)))
            e.setAudio(i, tmp.newFile("a$i.wav").path, 1000L + i)
        }
        return e
    }

    @Test
    fun withTextChangesTextAndClearsVoiceOnly() {
        val p = p3().withText(1, "new")
        assertEquals("new", p.scenes[1].text)
        assertNull(p.scenes[1].audioPath)
        assertEquals(0L, p.scenes[1].audioMs)
        assertEquals("/i1", p.scenes[1].imagePath)
        assertEquals(p3().scenes[0], p.scenes[0])
        assertEquals(p3().scenes[2], p.scenes[2])
    }

    @Test
    fun withoutSceneRemovesAndRenumbers() {
        val p = p3().withoutScene(1)
        assertEquals(listOf("a", "c"), p.scenes.map { it.text })
        assertEquals(listOf(0, 1), p.scenes.map { it.index })
        assertEquals("/i2", p.scenes[1].imagePath)
        assertEquals("/a2", p.scenes[1].audioPath)
    }

    @Test
    fun withoutSceneBadIndexChangesNothing() {
        assertEquals(p3(), p3().withoutScene(7))
    }

    @Test
    fun movedSceneSwapsAndRenumbers() {
        val p = p3().movedScene(0, 1)
        assertEquals(listOf("b", "a", "c"), p.scenes.map { it.text })
        assertEquals(listOf(0, 1, 2), p.scenes.map { it.index })
        assertEquals("/i0", p.scenes[1].imagePath)
        assertEquals("/a0", p.scenes[1].audioPath)
        val q = p3().movedScene(1, -1)
        assertEquals(listOf("b", "a", "c"), q.scenes.map { it.text })
    }

    @Test
    fun movedSceneOutOfRangeReturnsSameProject() {
        val p = p3()
        assertSame(p, p.movedScene(2, 1))
        assertSame(p, p.movedScene(0, -1))
        assertSame(p, p.movedScene(9, 1))
    }

    @Test
    fun editTextClearsVoiceDeletesAudioFileAndSaves() {
        val s = store()
        val e = fullEditor(s)
        val audio = e.state.project!!.scenes[1].audioPath!!
        e.editText(1, "  Changed text.  ")
        val sc = e.state.project!!.scenes[1]
        assertEquals("Changed text.", sc.text)
        assertNull(sc.audioPath)
        assertFalse(File(audio).exists())
        assertEquals(e.state.project, s.load("D"))
    }

    @Test
    fun editTextKeepsOtherScenesVoice() {
        val e = fullEditor()
        e.editText(1, "Changed.")
        assertTrue(e.state.project!!.scenes[0].audioPath != null)
        assertTrue(e.state.project!!.scenes[2].audioPath != null)
    }

    @Test
    fun blankEditIsRejected() {
        val e = fullEditor()
        e.editText(0, "   ")
        assertEquals("Scene text cannot be empty.", e.state.message)
        assertEquals("One.", e.state.project!!.scenes[0].text)
        assertTrue(e.state.project!!.scenes[0].audioPath != null)
    }

    @Test
    fun tooLongEditIsRejected() {
        val e = fullEditor()
        e.editText(0, "a".repeat(MAX_SCENE_CHARS + 1))
        assertEquals("Scene text is too long (max $MAX_SCENE_CHARS characters).", e.state.message)
        assertEquals("One.", e.state.project!!.scenes[0].text)
    }

    @Test
    fun sameTextKeepsVoice() {
        val e = fullEditor()
        val before = e.state.project
        e.editText(0, " One. ")
        assertEquals(before, e.state.project)
    }

    @Test
    fun editTextBadIndexOrNoProjectDoesNothing() {
        val e = editor()
        e.editText(0, "x")
        assertNull(e.state.project)
        val f = fullEditor()
        val before = f.state.project
        f.editText(9, "x")
        assertEquals(before, f.state.project)
    }

    @Test
    fun deleteSceneRemovesFilesRenumbersAndSaves() {
        val s = store()
        val e = fullEditor(s)
        val gone = e.state.project!!.scenes[1]
        e.deleteScene(1)
        val p = e.state.project!!
        assertEquals(listOf("One.", "Three."), p.scenes.map { it.text })
        assertEquals(listOf(0, 1), p.scenes.map { it.index })
        assertFalse(File(gone.imagePath!!).exists())
        assertFalse(File(gone.audioPath!!).exists())
        assertEquals(p, s.load("D"))
    }

    @Test
    fun deleteLastSceneLeavesEmptyProject() {
        val e = editor()
        e.create("D", "One.")
        e.deleteScene(0)
        assertEquals(0, e.state.project!!.scenes.size)
    }

    @Test
    fun moveSceneSavesNewOrder() {
        val s = store()
        val e = fullEditor(s)
        e.moveScene(0, 1)
        assertEquals(listOf("Two.", "One.", "Three."), e.state.project!!.scenes.map { it.text })
        assertEquals(e.state.project, s.load("D"))
        e.moveScene(2, 1)
        assertEquals(listOf("Two.", "One.", "Three."), s.load("D")!!.scenes.map { it.text })
    }

    @Test
    fun busyBlocksSceneEdits() {
        val e = fullEditor()
        val before = e.state.project
        e.setBusy(true, "x")
        e.editText(0, "Changed.")
        e.deleteScene(0)
        e.moveScene(0, 1)
        assertEquals(before, e.state.project)
    }
}
