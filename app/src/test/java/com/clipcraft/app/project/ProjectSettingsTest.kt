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

class ProjectSettingsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private var clock = 0L

    private fun store() = ProjectStore(File(tmp.root, "projects"))

    private fun editor(s: ProjectStore = store()) =
        ProjectEditor(s, File(tmp.root, "images")) { ++clock }

    private fun pic(vararg b: Byte) = ByteArrayInputStream(b)

    @Test
    fun defaultsAreCaptionsOnNoMusicVolume25() {
        val p = Project("A", emptyList())
        assertTrue(p.captionsOn)
        assertNull(p.musicPath)
        assertEquals(25, p.musicVolumePct)
    }

    @Test
    fun roundTripKeepsSettings() {
        val p = Project(
            "A", listOf(SceneItem(0, "x")),
            captionsOn = false, musicPath = "/m\\a.audio", musicVolumePct = 40,
        )
        assertEquals(p, decodeProject(encodeProject(p)))
    }

    @Test
    fun oldFileWithoutSettingsGetsDefaults() {
        val old = "clipcraft-project 1\nname=Old\nscene\ntext=Hi\nms=0\n"
        val p = decodeProject(old)!!
        assertTrue(p.captionsOn)
        assertNull(p.musicPath)
        assertEquals(25, p.musicVolumePct)
        assertEquals("Hi", p.scenes[0].text)
    }

    @Test
    fun sceneTextCannotBeMistakenForASetting() {
        val p = Project("A", listOf(SceneItem(0, "captions=0")))
        assertEquals(p, decodeProject(encodeProject(p)))
    }

    @Test
    fun setCaptionsSavesAndShows() {
        val s = store()
        val e = editor(s)
        e.create("D", "One.")
        e.setCaptions(false)
        assertFalse(e.state.project!!.captionsOn)
        assertFalse(s.load("D")!!.captionsOn)
        e.setCaptions(true)
        assertTrue(s.load("D")!!.captionsOn)
    }

    @Test
    fun setCaptionsWithoutProjectDoesNothing() {
        val e = editor()
        e.setCaptions(false)
        assertNull(e.state.project)
    }

    @Test
    fun setMusicCopiesFileAndSaves() {
        val s = store()
        val e = editor(s)
        e.create("D", "One.")
        e.setMusic(pic(1, 2, 3))
        val path = e.state.project!!.musicPath!!
        assertEquals(listOf<Byte>(1, 2, 3), File(path).readBytes().toList())
        assertEquals(path, s.load("D")!!.musicPath)
    }

    @Test
    fun replacingMusicDeletesOldFile() {
        val e = editor()
        e.create("D", "One.")
        e.setMusic(pic(1))
        val first = e.state.project!!.musicPath!!
        e.setMusic(pic(2))
        val second = e.state.project!!.musicPath!!
        assertFalse(first == second)
        assertFalse(File(first).exists())
        assertTrue(File(second).exists())
    }

    @Test
    fun nullStreamShowsMessageAndKeepsMusic() {
        val e = editor()
        e.create("D", "One.")
        e.setMusic(pic(1))
        val keep = e.state.project!!.musicPath
        e.setMusic(null)
        assertEquals("Could not open music.", e.state.message)
        assertEquals(keep, e.state.project!!.musicPath)
    }

    @Test
    fun emptyMusicFileIsRejected() {
        val e = editor()
        e.create("D", "One.")
        e.setMusic(ByteArrayInputStream(ByteArray(0)))
        assertNull(e.state.project!!.musicPath)
        assertEquals("Could not read music.", e.state.message)
    }

    @Test
    fun clearMusicDeletesFileAndPath() {
        val s = store()
        val e = editor(s)
        e.create("D", "One.")
        e.setMusic(pic(1))
        val path = e.state.project!!.musicPath!!
        e.clearMusic()
        assertNull(e.state.project!!.musicPath)
        assertNull(s.load("D")!!.musicPath)
        assertFalse(File(path).exists())
    }

    @Test
    fun volumeIsClampedAndSaved() {
        val s = store()
        val e = editor(s)
        e.create("D", "One.")
        e.setMusicVolume(150)
        assertEquals(100, e.state.project!!.musicVolumePct)
        e.setMusicVolume(-5)
        assertEquals(0, e.state.project!!.musicVolumePct)
        e.setMusicVolume(40)
        assertEquals(40, s.load("D")!!.musicVolumePct)
    }

    @Test
    fun busyBlocksSettingChanges() {
        val e = editor()
        e.create("D", "One.")
        e.setBusy(true, "x")
        e.setCaptions(false)
        e.setMusicVolume(80)
        e.setMusic(pic(1))
        assertTrue(e.state.project!!.captionsOn)
        assertEquals(25, e.state.project!!.musicVolumePct)
        assertNull(e.state.project!!.musicPath)
    }
}
