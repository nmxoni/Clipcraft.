package com.clipcraft.app.project

import java.io.File
import java.io.IOException

private const val HEADER = "clipcraft-project 1"

private fun esc(s: String): String = buildString {
    for (c in s) when (c) {
        '\\' -> append("\\\\")
        '\n' -> append("\\n")
        '\r' -> append("\\r")
        else -> append(c)
    }
}

private fun unesc(s: String): String {
    val sb = StringBuilder()
    var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c == '\\' && i + 1 < s.length) {
            when (s[i + 1]) {
                'n' -> sb.append('\n')
                'r' -> sb.append('\r')
                else -> sb.append(s[i + 1])
            }
            i += 2
        } else {
            sb.append(c)
            i++
        }
    }
    return sb.toString()
}

fun encodeProject(p: Project): String = buildString {
    append(HEADER).append('\n')
    append("name=").append(esc(p.name)).append('\n')
    append("captions=").append(if (p.captionsOn) "1" else "0").append('\n')
    p.musicPath?.let { append("music=").append(esc(it)).append('\n') }
    append("musicvol=").append(p.musicVolumePct).append('\n')
    for (s in p.scenes) {
        append("scene\n")
        append("text=").append(esc(s.text)).append('\n')
        s.imagePath?.let { append("image=").append(esc(it)).append('\n') }
        s.audioPath?.let { append("audio=").append(esc(it)).append('\n') }
        append("ms=").append(s.audioMs).append('\n')
    }
}

fun decodeProject(data: String): Project? {
    val lines = data.split("\n")
    if (lines.firstOrNull() != HEADER) return null
    var name: String? = null
    val scenes = mutableListOf<SceneItem>()
    var captions = true
    var music: String? = null
    var musicVol = DEFAULT_MUSIC_VOLUME_PCT
    var inScene = false
    var text: String? = null
    var image: String? = null
    var audio: String? = null
    var ms = 0L
    fun flush() {
        if (inScene) scenes.add(SceneItem(scenes.size, text ?: "", image, audio, ms))
        text = null
        image = null
        audio = null
        ms = 0L
    }
    for (line in lines.drop(1)) {
        when {
            line == "scene" -> { flush(); inScene = true }
            line.startsWith("name=") && !inScene -> name = unesc(line.removePrefix("name="))
            line.startsWith("captions=") && !inScene -> captions = line.removePrefix("captions=") != "0"
            line.startsWith("music=") && !inScene -> music = unesc(line.removePrefix("music="))
            line.startsWith("musicvol=") && !inScene ->
                musicVol = line.removePrefix("musicvol=").toIntOrNull()?.coerceIn(0, 100)
                    ?: DEFAULT_MUSIC_VOLUME_PCT
            line.startsWith("text=") -> text = unesc(line.removePrefix("text="))
            line.startsWith("image=") -> image = unesc(line.removePrefix("image="))
            line.startsWith("audio=") -> audio = unesc(line.removePrefix("audio="))
            line.startsWith("ms=") -> ms = line.removePrefix("ms=").toLongOrNull() ?: return null
        }
    }
    flush()
    return Project(name ?: return null, scenes, captions, music, musicVol)
}

class ProjectStore(private val dir: File) {
    private fun fileFor(name: String): File {
        val safe = name.trim()
            .map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }
            .joinToString("")
            .ifEmpty { "Untitled" }
        return File(dir, "$safe.ccp")
    }

    fun save(p: Project): File {
        dir.mkdirs()
        val f = fileFor(p.name)
        val tmp = File(dir, f.name + ".tmp")
        tmp.writeText(encodeProject(p))
        if (!tmp.renameTo(f)) {
            f.delete()
            if (!tmp.renameTo(f)) throw IOException("Cannot save project")
        }
        return f
    }

    fun load(name: String): Project? {
        val f = fileFor(name)
        if (!f.exists()) return null
        return decodeProject(f.readText())
    }

    fun list(): List<String> =
        dir.listFiles { f -> f.name.endsWith(".ccp") }
            ?.mapNotNull { decodeProject(it.readText())?.name }
            ?.sorted()
            ?: emptyList()

    fun delete(name: String): Boolean = fileFor(name).delete()
}
