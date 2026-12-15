package com.clipcraft.app.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectTest {
    @Test
    fun textBecomesScenes() {
        val p = projectFromText("Demo", "One. Two.")
        assertEquals("Demo", p.name)
        assertEquals(listOf("One.", "Two."), p.scenes.map { it.text })
        assertEquals(listOf(0, 1), p.scenes.map { it.index })
    }

    @Test
    fun blankTextGivesNoScenesAndBlankNameBecomesUntitled() {
        val p = projectFromText("  ", " \n ")
        assertEquals("Untitled", p.name)
        assertTrue(p.scenes.isEmpty())
    }

    @Test
    fun shortAudioUsesMinimumDuration() {
        assertEquals(1500L, SceneItem(0, "a", audioMs = 500).durationMs())
        assertEquals(4000L, SceneItem(0, "a", audioMs = 4000).durationMs())
    }

    @Test
    fun startTimesAndTotalAddUp() {
        val p = Project("P", listOf(
            SceneItem(0, "a", audioMs = 4000),
            SceneItem(1, "b", audioMs = 500),
        ))
        assertEquals(listOf(0L, 4000L), p.startTimesMs())
        assertEquals(5500L, p.totalMs())
    }

    @Test
    fun withImageChangesOnlyThatScene() {
        val p = projectFromText("P", "One. Two.").withImage(1, "/x.jpg")
        assertNull(p.scenes[0].imagePath)
        assertEquals("/x.jpg", p.scenes[1].imagePath)
    }

    @Test
    fun withAudioChangesOnlyThatScene() {
        val p = projectFromText("P", "One. Two.").withAudio(0, "/a.wav", 2000)
        assertEquals("/a.wav", p.scenes[0].audioPath)
        assertEquals(2000L, p.scenes[0].audioMs)
        assertNull(p.scenes[1].audioPath)
    }

    @Test
    fun missingListsEachGap() {
        val p = projectFromText("P", "One. Two.")
        assertEquals(4, p.missing().size)
        assertFalse(p.isReadyToExport())
        val half = p.withImage(0, "/x.jpg").withAudio(0, "/a.wav", 2000)
        assertEquals(listOf("Scene 2: no picture", "Scene 2: no voice"), half.missing())
        assertFalse(half.isReadyToExport())
    }

    @Test
    fun fullProjectIsReady() {
        val p = projectFromText("P", "One. Two.")
            .withImage(0, "/x.jpg").withAudio(0, "/a.wav", 2000)
            .withImage(1, "/y.jpg").withAudio(1, "/b.wav", 3000)
        assertTrue(p.missing().isEmpty())
        assertTrue(p.isReadyToExport())
    }

    @Test
    fun emptyProjectIsNotReady() {
        assertFalse(Project("P", emptyList()).isReadyToExport())
    }
}
