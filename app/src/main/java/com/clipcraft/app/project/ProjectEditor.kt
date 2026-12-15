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

data class EditorState(val project: Project? = null, val message: String = "")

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

    fun create(name: String, text: String) {
        val p = projectFromText(name, text)
        if (p.scenes.isEmpty()) {
            update(state.copy(message = "Type some text first."))
            return
        }
        saveAndShow(p, "${p.scenes.size} scenes made.")
    }

    fun open(name: String) {
        val p = store.load(name)
        if (p == null) {
            update(state.copy(message = "Project not found."))
        } else {
            update(EditorState(p, "Opened ${p.name}."))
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

    private fun saveAndShow(p: Project, msg: String) {
        try {
            store.save(p)
            update(EditorState(p, msg))
        } catch (e: IOException) {
            update(EditorState(p, "Could not save project."))
        }
    }
}
