package com.clipcraft.app.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionPlacementTest {

    @Test
    fun oneLineBoxSitsAboveBottomMargin() {
        assertEquals(1040, captionBoxTop(1280, 1, 60f, 140, 20))
    }

    @Test
    fun moreLinesMakeTheBoxStartHigher() {
        val one = captionBoxTop(1280, 1, 60f, 140, 20)
        val three = captionBoxTop(1280, 3, 60f, 140, 20)
        assertTrue(three < one)
        assertEquals(one - 120, three)
    }

    @Test
    fun boxTopIsNeverNegative() {
        assertEquals(0, captionBoxTop(1280, 100, 60f, 140, 20))
    }

    @Test
    fun sizesGoFromBiggestToSmallest() {
        assertEquals(CAPTION_SIZES.sortedDescending(), CAPTION_SIZES)
        assertTrue(CAPTION_SIZES.isNotEmpty())
    }

    @Test
    fun longTextIsCutToMaxLinesAndFitsWidth() {
        val maxWidth = (EXPORT_WIDTH - 2 * CAPTION_MARGIN_X).toFloat()
        val measure = { s: String, size: Float -> s.length * size * 0.5f }
        val text = "word ".repeat(80)
        val layout = fitCaption(text, maxWidth, CAPTION_MAX_LINES, CAPTION_SIZES, measure)
        assertEquals(CAPTION_MAX_LINES, layout.lines.size)
        assertTrue(layout.lines.last().endsWith("…"))
        assertTrue(layout.lines.all { measure(it, layout.textSize) <= maxWidth })
    }

    @Test
    fun shortTextUsesBiggestSizeOnOneLine() {
        val maxWidth = (EXPORT_WIDTH - 2 * CAPTION_MARGIN_X).toFloat()
        val layout = fitCaption(
            "Hello there", maxWidth, CAPTION_MAX_LINES, CAPTION_SIZES,
        ) { s, size -> s.length * size * 0.5f }
        assertEquals(1, layout.lines.size)
        assertEquals(CAPTION_SIZES.first(), layout.textSize, 0.0001f)
    }
}
