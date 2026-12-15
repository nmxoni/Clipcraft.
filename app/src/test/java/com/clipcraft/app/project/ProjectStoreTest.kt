package com.clipcraft.app.project

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProjectStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun store() = ProjectStore(File(tmp.root, "projects"))

    private val sample = Project(
        "Demo",
        listOf(
            SceneItem(0, "Line\\one\nsecond", "/x/y.jpg", "/a.wav", 2500),
            SceneItem(1, "नमस्ते।"),
        ),
    )

    @Test
    fun roundTripKeepsEverything() {
        assertEquals(sample, decodeProject(encodeProject(sample)))
    }

    @Test
    fun badHeaderGivesNull() {
        assertNull(decodeProject("hello\nname=x\n"))
    }

    @Test
    fun emptyDataGivesNull() {
        assertNull(decodeProject(""))
    }

    @Test
    fun saveThenLoad() {
        val s = store()
        s.save(sample)
        assertEquals(sample, s.load("Demo"))
    }

    @Test
    fun loadMissingGivesNull() {
        assertNull(store().load("Nope"))
    }

    @Test
    fun saveTwiceOverwrites() {
        val s = store()
        s.save(sample)
        val changed = sample.copy(scenes = listOf(SceneItem(0, "Only")))
        s.save(changed)
        assertEquals(changed, s.load("Demo"))
        assertEquals(1, s.list().size)
    }

    @Test
    fun listShowsSortedNames() {
        val s = store()
        s.save(Project("Bravo", emptyList()))
        s.save(Project("Alpha", emptyList()))
        assertEquals(listOf("Alpha", "Bravo"), s.list())
    }

    @Test
    fun badNameStaysInsideFolder() {
        val s = store()
        val f = s.save(Project("../evil", emptyList()))
        assertEquals(File(tmp.root, "projects").canonicalPath, f.parentFile!!.canonicalPath)
    }

    @Test
    fun deleteRemovesProject() {
        val s = store()
        s.save(sample)
        assertTrue(s.delete("Demo"))
        assertNull(s.load("Demo"))
    }
}
