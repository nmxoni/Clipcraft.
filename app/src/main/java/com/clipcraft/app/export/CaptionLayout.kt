package com.clipcraft.app.export

import java.text.BreakIterator
import java.util.Locale

class CaptionLayout(val lines: List<String>, val textSize: Float)

private fun graphemes(s: String): List<String> {
    val it = BreakIterator.getCharacterInstance(Locale.ROOT)
    it.setText(s)
    val out = ArrayList<String>()
    var start = it.first()
    var end = it.next()
    while (end != BreakIterator.DONE) {
        out.add(s.substring(start, end))
        start = end
        end = it.next()
    }
    return out
}

private fun breakWord(w: String, maxWidth: Float, measure: (String) -> Float): List<String> {
    val out = ArrayList<String>()
    var cur = ""
    for (g in graphemes(w)) {
        if (cur.isNotEmpty() && measure(cur + g) > maxWidth) {
            out.add(cur)
            cur = g
        } else {
            cur += g
        }
    }
    if (cur.isNotEmpty()) out.add(cur)
    return out
}

fun wrapLines(text: String, maxWidth: Float, measure: (String) -> Float): List<String> {
    require(maxWidth > 0f)
    val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val lines = ArrayList<String>()
    var cur = ""
    for (w in words) {
        val cand = if (cur.isEmpty()) w else "$cur $w"
        if (measure(cand) <= maxWidth) {
            cur = cand
            continue
        }
        if (cur.isNotEmpty()) {
            lines.add(cur)
            cur = ""
        }
        if (measure(w) <= maxWidth) {
            cur = w
        } else {
            val pieces = breakWord(w, maxWidth, measure)
            for (i in 0 until pieces.size - 1) lines.add(pieces[i])
            cur = pieces.last()
        }
    }
    if (cur.isNotEmpty()) lines.add(cur)
    return lines
}

private fun ellipsize(line: String, maxWidth: Float, measure: (String) -> Float): String {
    val g = graphemes(line).toMutableList()
    while (g.isNotEmpty() && measure(g.joinToString("") + "…") > maxWidth) {
        g.removeAt(g.size - 1)
    }
    return g.joinToString("") + "…"
}

/** sizes must go from biggest to smallest. */
fun fitCaption(
    text: String,
    maxWidth: Float,
    maxLines: Int,
    sizes: List<Float>,
    measure: (String, Float) -> Float,
): CaptionLayout {
    require(sizes.isNotEmpty() && maxLines > 0)
    if (text.isBlank()) return CaptionLayout(emptyList(), sizes.first())
    var last: List<String> = emptyList()
    for (size in sizes) {
        val lines = wrapLines(text, maxWidth) { measure(it, size) }
        if (lines.size <= maxLines) return CaptionLayout(lines, size)
        last = lines
    }
    val size = sizes.last()
    val cut = last.take(maxLines).toMutableList()
    cut[maxLines - 1] = ellipsize(cut[maxLines - 1], maxWidth) { measure(it, size) }
    return CaptionLayout(cut, size)
}

const val CAPTION_MARGIN_X = 48
const val CAPTION_MAX_LINES = 5
const val CAPTION_BOTTOM_MARGIN = 140
const val CAPTION_PAD = 20
val CAPTION_SIZES: List<Float> = listOf(56f, 48f, 40f, 34f, 28f)

/** Top edge (pixels) of the caption box: [lines] rows of [linePitch] plus padding, above the bottom margin. */
fun captionBoxTop(frameH: Int, lines: Int, linePitch: Float, bottomMargin: Int, pad: Int): Int {
    val boxH = (lines * linePitch).toInt() + 2 * pad
    return maxOf(0, frameH - bottomMargin - boxH)
}
