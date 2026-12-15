package com.clipcraft.app.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionLayoutTest {
    private val chars: (String) -> Float = { it.length.toFloat() }
    private val scaled: (String, Float) -> Float = { s, size -> s.length * size }

    @Test
    fun blankGivesNoLines() {
        assertEquals(emptyList<String>(), wrapLines("  \n ", 10f, chars))
        assertEquals(emptyList<String>(), wrapLines("", 10f, chars))
    }

    @Test
    fun wordsFillLineGreedy() {
        assertEquals(listOf("aaa bbb", "ccc"), wrapLines("aaa bbb ccc", 7f, chars))
    }

    @Test
    fun narrowWidthGivesOneWordPerLine() {
        assertEquals(listOf("aaa", "bbb", "ccc"), wrapLines("aaa bbb ccc", 3f, chars))
    }

    @Test
    fun extraSpacesAndNewlinesAreOneSpace() {
        assertEquals(listOf("a b", "c"), wrapLines("a  b\nc", 3f, chars))
    }

    @Test
    fun longWordIsBrokenIntoPieces() {
        assertEquals(listOf("abcd", "efgh", "ij"), wrapLines("abcdefghij", 4f, chars))
    }

    @Test
    fun longWordAfterShortWord() {
        assertEquals(
            listOf("hi", "abcd", "efgh", "ij"),
            wrapLines("hi abcdefghij", 4f, chars),
        )
    }

    @Test
    fun hindiWordsWrapAtSpaces() {
        assertEquals(
            listOf("नमस्ते", "दोस्तों"),
            wrapLines("नमस्ते दोस्तों", 7f, chars),
        )
        assertEquals(
            listOf("नमस्ते दोस्तों"),
            wrapLines("नमस्ते दोस्तों", 100f, chars),
        )
    }

    @Test
    fun noNonWhitespaceTextIsLost() {
        val samples = listOf(
            "Hello world, this is a long caption for a scene.",
            "नमस्ते दोस्तों। आप कैसे हैं?",
            "x".repeat(40) + " tail",
        )
        for (t in samples) {
            val joined = wrapLines(t, 5f, chars).joinToString("")
            assertEquals(t.filterNot { it.isWhitespace() }, joined.filterNot { it.isWhitespace() })
        }
    }

    @Test
    fun asciiLinesNeverExceedWidth() {
        val lines = wrapLines("Hello world, this is a long caption for a scene.", 8f, chars)
        assertTrue(lines.all { it.length <= 8 })
    }

    @Test
    fun fitKeepsBiggestSizeWhenItFits() {
        val l = fitCaption("aaa bbb ccc", 70f, 2, listOf(10f, 8f, 6f), scaled)
        assertEquals(10f, l.textSize, 0.0001f)
        assertEquals(listOf("aaa bbb", "ccc"), l.lines)
    }

    @Test
    fun fitShrinksFontWhenTooManyLines() {
        val l = fitCaption("aaa bbb ccc", 70f, 1, listOf(10f, 8f, 6f), scaled)
        assertEquals(6f, l.textSize, 0.0001f)
        assertEquals(listOf("aaa bbb ccc"), l.lines)
    }

    @Test
    fun fitCutsWithEllipsisWhenNothingFits() {
        val l = fitCaption("aaa bbb ccc ddd eee fff", 70f, 2, listOf(10f), scaled)
        assertEquals(10f, l.textSize, 0.0001f)
        assertEquals(listOf("aaa bbb", "ccc dd…"), l.lines)
    }

    @Test
    fun fitBlankGivesNoLines() {
        val l = fitCaption("  ", 70f, 2, listOf(10f, 8f), scaled)
        assertTrue(l.lines.isEmpty())
    }
}
