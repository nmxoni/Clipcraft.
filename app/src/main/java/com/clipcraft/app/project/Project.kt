package com.clipcraft.app.project

import com.clipcraft.app.text.splitScenes

const val MIN_SCENE_MS = 1500L
const val MAX_SCENE_CHARS = 500
const val DEFAULT_MUSIC_VOLUME_PCT = 25

data class SceneItem(
    val index: Int,
    val text: String,
    val imagePath: String? = null,
    val audioPath: String? = null,
    val audioMs: Long = 0L,
)

data class Project(
    val name: String,
    val scenes: List<SceneItem>,
    val captionsOn: Boolean = true,
    val musicPath: String? = null,
    val musicVolumePct: Int = DEFAULT_MUSIC_VOLUME_PCT,
)

fun SceneItem.durationMs(): Long = maxOf(audioMs, MIN_SCENE_MS)

fun projectFromText(name: String, text: String): Project =
    Project(
        name.trim().ifEmpty { "Untitled" },
        splitScenes(text).map { SceneItem(it.index, it.text) },
    )

fun Project.totalMs(): Long = scenes.sumOf { it.durationMs() }

fun Project.startTimesMs(): List<Long> {
    var t = 0L
    return scenes.map { val s = t; t += it.durationMs(); s }
}

fun Project.withImage(index: Int, path: String?): Project =
    copy(scenes = scenes.map { if (it.index == index) it.copy(imagePath = path) else it })

fun Project.withAudio(index: Int, path: String, ms: Long): Project =
    copy(scenes = scenes.map {
        if (it.index == index) it.copy(audioPath = path, audioMs = ms) else it
    })

fun Project.missing(): List<String> {
    val out = mutableListOf<String>()
    for (s in scenes) {
        if (s.imagePath == null) out.add("Scene ${s.index + 1}: no picture")
        if (s.audioPath == null || s.audioMs <= 0L) out.add("Scene ${s.index + 1}: no voice")
    }
    return out
}

fun Project.isReadyToExport(): Boolean = scenes.isNotEmpty() && missing().isEmpty()

private fun List<SceneItem>.renumbered(): List<SceneItem> =
    mapIndexed { i, s -> s.copy(index = i) }

/** New text for one scene. Its voice no longer matches, so the voice is cleared. */
fun Project.withText(index: Int, text: String): Project =
    copy(scenes = scenes.map {
        if (it.index == index) it.copy(text = text, audioPath = null, audioMs = 0L) else it
    })

fun Project.withoutScene(index: Int): Project =
    if (index !in scenes.indices) this
    else copy(scenes = scenes.filterIndexed { i, _ -> i != index }.renumbered())

/** Moves a scene by [delta] places (-1 up, +1 down). Out of range returns this same project. */
fun Project.movedScene(index: Int, delta: Int): Project {
    val to = index + delta
    if (index !in scenes.indices || to !in scenes.indices || delta == 0) return this
    val list = scenes.toMutableList()
    val item = list.removeAt(index)
    list.add(to, item)
    return copy(scenes = list.renumbered())
}
