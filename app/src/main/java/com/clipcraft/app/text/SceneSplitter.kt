package com.clipcraft.app.text

data class Scene(val index: Int, val text: String, val start: Int, val end: Int)

private val ABBREVIATIONS = setOf(
    "dr", "mr", "mrs", "ms", "prof", "sr", "jr", "st", "vs", "etc", "no", "e.g", "i.e"
)

private fun isDecimalDot(t: String, i: Int): Boolean =
    t[i] == '.' && i > 0 && i + 1 < t.length && t[i - 1].isDigit() && t[i + 1].isDigit()

private fun isAbbreviationDot(t: String, i: Int): Boolean {
    if (t[i] != '.') return false
    var s = i
    while (s > 0 && (t[s - 1].isLetter() || t[s - 1] == '.')) s--
    return t.substring(s, i).lowercase() in ABBREVIATIONS
}

private fun isBoundary(t: String, i: Int): Boolean {
    val c = t[i]
    if (c == '\n' || c == '।') return true
    if (c == '?' || c == '!') return true
    if (c == '.') return !isDecimalDot(t, i) && !isAbbreviationDot(t, i)
    return false
}

/** Trims [from, to) and adds scenes, breaking pieces longer than maxChars at comma or space. */
private fun addPiece(text: String, from: Int, to: Int, maxChars: Int, out: MutableList<Pair<Int, Int>>) {
    var s = from
    var e = to
    while (s < e && text[s].isWhitespace()) s++
    while (e > s && text[e - 1].isWhitespace()) e--
    while (e - s > maxChars) {
        var cut = -1
        var i = s + maxChars
        while (i > s) {
            if (text[i - 1] == ',' || text[i - 1].isWhitespace()) { cut = i; break }
            i--
        }
        if (cut == -1) cut = s + maxChars
        var ce = cut
        while (ce > s && text[ce - 1].isWhitespace()) ce--
        if (ce > s) out.add(s to ce)
        s = cut
        while (s < e && text[s].isWhitespace()) s++
    }
    if (e > s) out.add(s to e)
}

fun splitScenes(text: String, maxChars: Int = 220): List<Scene> {
    require(maxChars > 0)
    if (text.isBlank()) return emptyList()
    val spans = mutableListOf<Pair<Int, Int>>()
    var start = 0
    var i = 0
    while (i < text.length) {
        if (isBoundary(text, i)) {
            var end = i + 1
            while (end < text.length && (text[end] == '.' || text[end] == '?' || text[end] == '!' || text[end] == '।')) end++
            addPiece(text, start, end, maxChars, spans)
            start = end
            i = end
        } else {
            i++
        }
    }
    addPiece(text, start, text.length, maxChars, spans)
    return spans.mapIndexed { idx, (s, e) -> Scene(idx, text.substring(s, e), s, e) }
}
