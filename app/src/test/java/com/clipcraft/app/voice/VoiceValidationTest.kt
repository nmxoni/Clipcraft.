package com.clipcraft.app.voice

import com.clipcraft.app.text.splitScenes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceValidationTest {

    @Test
    fun blankTextThrowsEmptyText() {
        assertThrows(VoiceError.EmptyText::class.java) { validateSpeechText("  \n ", 4000) }
        assertThrows(VoiceError.EmptyText::class.java) { validateSpeechText("", 4000) }
    }

    @Test
    fun textOverLimitThrowsTooLong() {
        assertThrows(VoiceError.TooLong::class.java) { validateSpeechText("a".repeat(4001), 4000) }
    }

    @Test
    fun textAtLimitIsAccepted() {
        assertEquals(4000, validateSpeechText("a".repeat(4000), 4000).length)
    }

    @Test
    fun textIsTrimmed() {
        assertEquals("Hello", validateSpeechText("  Hello \n", 4000))
    }

    @Test
    fun scenesFromLongTextAllFitEngineLimit() {
        val long = (1..3000).joinToString(" ") { "word$it" } + "."
        val scenes = splitScenes(long)
        assertTrue(scenes.size > 1)
        assertTrue(scenes.all { validateSpeechText(it.text, 4000).isNotEmpty() })
    }
}
