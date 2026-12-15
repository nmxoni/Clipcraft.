package com.clipcraft.app.export

import com.clipcraft.app.project.Project
import com.clipcraft.app.project.ProjectEditor
import com.clipcraft.app.project.isReadyToExport
import com.clipcraft.app.project.missing
import java.io.File

interface VideoEncoder {
    fun encode(project: Project, timeline: Timeline, out: File, onProgress: (Int) -> Unit)
}

class ExportController(
    private val editor: ProjectEditor,
    private val encoder: VideoEncoder,
    private val tempDir: File,
    private val publish: (File) -> String,
    private val background: (() -> Unit) -> Unit,
    private val main: (() -> Unit) -> Unit,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val timelineOf: (Project) -> Timeline = ::buildTimeline,
) {
    fun export() {
        if (editor.state.busy) return
        val p = editor.state.project
        if (p == null) {
            editor.showMessage("Make scenes first.")
            return
        }
        if (!p.isReadyToExport()) {
            editor.showMessage("Not ready: ${p.missing().firstOrNull() ?: "no scenes"}")
            return
        }
        editor.setBusy(true, "Exporting 0%...")
        background {
            val safe = p.name.map { if (it.isLetterOrDigit()) it else '_' }
                .joinToString("").ifEmpty { "video" }
            val out = File(tempDir, "$safe-${now()}.mp4")
            val result = try {
                val timeline = timelineOf(p)
                tempDir.mkdirs()
                encoder.encode(p, timeline, out) { pct ->
                    main { if (editor.state.busy) editor.showMessage("Exporting $pct%...") }
                }
                "Video saved: ${publish(out)}"
            } catch (e: ExportError) {
                out.delete()
                e.message ?: "Export failed."
            } catch (e: OutOfMemoryError) {
                out.delete()
                "Export failed: not enough memory. Use smaller pictures."
            } catch (e: Exception) {
                out.delete()
                "Export failed: ${e.message}"
            }
            main { editor.setBusy(false, result) }
        }
    }
}
