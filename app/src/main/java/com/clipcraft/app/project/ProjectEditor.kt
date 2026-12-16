package com.clipcraft.app.project

import java.io.File
import java.io.IOException
import java.io.InputStream

fun copyImage(input: InputStream, dir: File, name: String): File {
    dir.mkdirs()
    val out = File(dir, name)
    try {
        input.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
        if (out.length() == 0L) throw IOException("Picture is empty.")
    } catch (e: IOException) {
        out.delete()
        throw e
    }
    return out
}

data class EditorState(
    val project: Project? = null,
    val message: String = "",
    val busy: Boolean = false,
)

class ProjectEditor(
    private val store: ProjectStore,
    private val imageDir: File,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    var state: EditorState = EditorState()
        private set
    var listener: ((EditorState) -> Unit)? = null

    private fun update(s: EditorState) {
        state = s
        listener?.invoke(s)
    }

    fun showMessage(msg: String) = update(state.copy(message = msg))

    fun setBusy(busy: Boolean, msg: String) =
        update(state.copy(busy = busy, message = msg))

    fun create(name: String, text: String) {
        if (state.busy) return
        val p = projectFromText(name, text)
        if (p.scenes.isEmpty()) {
            update(state.copy(message = "Type some text first."))
            return
        }
        saveAndShow(p, "${p.scenes.size} scenes made.")
    }

    fun open(name: String) {
        if (state.busy) return
        val p = store.load(name)
        if (p == null) {
            update(state.copy(message = "Project not found."))
        } else {
            update(state.copy(project = p, message = "Opened ${p.name}."))
        }
    }

    fun setImage(index: Int, input: InputStream?) {
        val p = state.project
        if (p == null || index !in p.scenes.indices) {
            input?.close()
            return
        }
        if (input == null) {
            update(state.copy(message = "Could not open picture."))
            return
        }
        try {
            val f = copyImage(input, imageDir, "scene-$index-${now()}.img")
            val old = p.scenes[index].imagePath
            if (old != null && old != f.path) File(old).delete()
            saveAndShow(p.withImage(index, f.path), "Picture set for scene ${index + 1}.")
        } catch (e: IOException) {
            update(state.copy(message = "Could not read picture."))
        }
    }

    fun setAudio(index: Int, path: String, ms: Long) {
        val p = state.project
        if (p == null || index !in p.scenes.indices) return
        val old = p.scenes[index].audioPath
        if (old != null && old != path) File(old).delete()
        saveAndShow(p.withAudio(index, path, ms), state.message)
    }

    fun setCaptions(on: Boolean) {
        val p = state.project ?: return
        if (state.busy) return
        saveAndShow(p.copy(captionsOn = on), state.message)
    }

    fun setMusic(input: InputStream?) {
        val p = state.project
        if (p == null || state.busy) {
            input?.close()
            return
        }
        if (input == null) {
            update(state.copy(message = "Could not open music."))
            return
        }
        try {
            val f = copyImage(input, imageDir, "music-${now()}.audio")
            val old = p.musicPath
            if (old != null && old != f.path) File(old).delete()
            saveAndShow(p.copy(musicPath = f.path), "Music added.")
        } catch (e: IOException) {
            update(state.copy(message = "Could not read music."))
        }
    }

    fun clearMusic() {
        val p = state.project ?: return
        if (state.busy) return
        p.musicPath?.let { File(it).delete() }
        saveAndShow(p.copy(musicPath = null), "Music removed.")
    }

    fun setMusicVolume(pct: Int) {
        val p = state.project ?: return
        if (state.busy) return
        saveAndShow(p.copy(musicVolumePct = pct.coerceIn(0, 100)), state.message)
    }

    fun editText(index: Int, newText: String) {
        val p = state.project ?: return
        if (state.busy || index !in p.scenes.indices) return
        val t = newText.trim()
        if (t.isEmpty()) {
            update(state.copy(message = "Scene text cannot be empty."))
            return
        }
        if (t.length > MAX_SCENE_CHARS) {
            update(state.copy(message = "Scene text is too long (max $MAX_SCENE_CHARS characters)."))
            return
        }
        val scene = p.scenes[index]
        if (t == scene.text) return
        scene.audioPath?.let { File(it).delete() }
        saveAndShow(p.withText(index, t), "Scene ${index + 1} changed. Make voices again.")
    }

    fun deleteScene(index: Int) {
        val p = state.project ?: return
        if (state.busy || index !in p.scenes.indices) return
        val s = p.scenes[index]
        s.imagePath?.let { File(it).delete() }
        s.audioPath?.let { File(it).delete() }
        saveAndShow(p.withoutScene(index), "Scene ${index + 1} deleted.")
    }

    fun moveScene(index: Int, delta: Int) {
        val p = state.project ?: return
        if (state.busy) return
        val q = p.movedScene(index, delta)
        if (q === p) return
        saveAndShow(q, "Scene moved.")
    }

    private fun saveAndShow(p: Project, msg: String) {
        try {
            store.save(p)
            update(state.copy(project = p, message = msg))
        } catch (e: IOException) {
            update(state.copy(project = p, message = "Could not save project."))
        }
    }
}
