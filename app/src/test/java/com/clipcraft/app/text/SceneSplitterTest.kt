package com.clipcraft.app.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneSplitterTest {

    @Test
    fun blankGivesEmptyList() {
        assertEquals(emptyList<Scene>(), splitScenes("  \n "))
        assertEquals(emptyList<Scene>(), splitScenes(""))
    }

    @Test
    fun splitsOnSentenceEnders() {
        val s = splitScenes("Hi. How are you? Fine!")
        assertEquals(listOf("Hi.", "How are you?", "Fine!"), s.map { it.text })
    }

    @Test
    fun splitsOnHindiDanda() {
        val s = splitScenes("नमस्ते। आप कैसे हैं।")
        assertEquals(listOf("नमस्ते।", "आप कैसे हैं।"), s.map { it.text })
    }

    @Test
    fun splitsOnNewline() {
        val s = splitScenes("Line one\nLine two")
        assertEquals(listOf("Line one", "Line two"), s.map { it.text })
    }

    @Test
    fun keepsDecimalNumbersTogether() {
        val s = splitScenes("Pi is 3.5 roughly. Next.")
        assertEquals(listOf("Pi is 3.5 roughly.", "Next."), s.map { it.text })
    }

    @Test
    fun keepsAbbreviationsTogether() {
        val s = splitScenes("Dr. Rao came. He left.")
        assertEquals(listOf("Dr. Rao came.", "He left."), s.map { it.text })
    }

    @Test
    fun mixedHindiEnglishKeepsOrder() {
        val s = splitScenes("Hello दोस्तों। Welcome back!")
        assertEquals(listOf("Hello दोस्तों।", "Welcome back!"), s.map { it.text })
    }

    @Test
    fun indexesStartAtZeroAndTrimText() {
        val s = splitScenes("  One.   Two.  ")
        assertEquals(listOf(0, 1), s.map { it.index })
        assertEquals(listOf("One.", "Two."), s.map { it.text })
    }

    @Test
    fun offsetsPointIntoOriginalText() {
        val original = "  One.   Two.  "
        for (sc in splitScenes(original)) {
            assertEquals(sc.text, original.substring(sc.start, sc.end))
        }
    }

    @Test
    fun longSentenceSplitsUnderMax() {
        val long = (1..120).joinToString(" ") { "word$it" } + "."
        val s = splitScenes(long, maxChars = 220)
        assertTrue(s.size > 1)
        assertTrue(s.all { it.text.length <= 220 })
        assertEquals(long.split(" "), s.flatMap { it.text.split(" ") })
    }

    @Test
    fun noWordIsCutInTheMiddle() {
        val long = (1..120).joinToString(" ") { "word$it" }
        val words = long.split(" ").toSet()
        val s = splitScenes(long, maxChars = 50)
        assertTrue(s.flatMap { it.text.split(" ") }.all { it in words })
    }

    @Test
    fun noNonWhitespaceTextIsLost() {
        val samples = listOf(
            "Hi. How are you? Fine!",
            "नमस्ते। आप कैसे हैं।",
            "Dr. Rao paid 3.5 lakh, then left.\nNext line here",
            "A, B, C. " + "x ".repeat(300),
        )
        for (t in samples) {
            val joined = splitScenes(t).joinToString("") { it.text }
            assertEquals(t.filterNot { it.isWhitespace() }, joined.filterNot { it.isWhitespace() })
        }
    }
}
