package com.clipcraft.app.project

import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProjectEditorTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private var clock = 0L

    private fun store() = ProjectStore(File(tmp.root, "projects"))

    private fun editor(s: ProjectStore = store()) =
        ProjectEditor(s, File(tmp.root, "images")) { ++clock }

    private fun pic(vararg b: Byte) = ByteArrayInputStream(b)

    @Test
    fun createMakesScenesAndSaves() {
        val s = store()
        val e = editor(s)
        e.create("Demo", "One. Two.")
        assertEquals(2, e.state.project!!.scenes.size)
        assertEquals(e.state.project, s.load("Demo"))
    }

    @Test
    fun blankTextMakesNoProject() {
        val e = editor()
        e.create("Demo", "  ")
        assertNull(e.state.project)
        assertEquals("Type some text first.", e.state.message)
    }

    @Test
    fun setImageCopiesFileAndSaves() {
        val s = store()
        val e = editor(s)
        e.create("Demo", "One. Two.")
        e.setImage(1, pic(1, 2, 3))
        val path = e.state.project!!.scenes[1].imagePath!!
        assertEquals(listOf<Byte>(1, 2, 3), File(path).readBytes().toList())
        assertNull(e.state.project!!.scenes[0].imagePath)
        assertEquals(path, s.load("Demo")!!.scenes[1].imagePath)
    }

    @Test
    fun setImageAgainDeletesOldFile() {
        val e = editor()
        e.create("Demo", "One.")
        e.setImage(0, pic(1))
        val first = e.state.project!!.scenes[0].imagePath!!
        e.setImage(0, pic(2))
        val second = e.state.project!!.scenes[0].imagePath!!
        assertFalse(File(first).exists())
        assertTrue(File(second).exists())
    }

    @Test
    fun badIndexIsIgnored() {
        val e = editor()
        e.create("Demo", "One.")
        val before = e.state.project
        e.setImage(5, pic(1))
        assertEquals(before, e.state.project)
        assertFalse(File(tmp.root, "images").exists())
    }

    @Test
    fun setImageBeforeCreateIsIgnored() {
        val e = editor()
        e.setImage(0, pic(1))
        assertNull(e.state.project)
    }

    @Test
    fun emptyPictureShowsError() {
        val e = editor()
        e.create("Demo", "One.")
        e.setImage(0, pic())
        assertNull(e.state.project!!.scenes[0].imagePath)
        assertEquals("Could not read picture.", e.state.message)
    }

    @Test
    fun nullStreamShowsError() {
        val e = editor()
        e.create("Demo", "One.")
        e.setImage(0, null)
        assertEquals("Could not open picture.", e.state.message)
    }

    @Test
    fun openLoadsSavedProject() {
        val s = store()
        val saved = projectFromText("Demo", "One. Two.").withImage(0, "/x.img")
        s.save(saved)
        val e = editor(s)
        e.open("Demo")
        assertEquals(saved, e.state.project)
    }

    @Test
    fun openMissingShowsMessage() {
        val e = editor()
        e.open("Nope")
        assertNull(e.state.project)
        assertEquals("Project not found.", e.state.message)
    }
}
