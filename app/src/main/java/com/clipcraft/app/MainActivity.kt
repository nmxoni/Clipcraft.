package com.clipcraft.app

import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.clipcraft.app.export.AndroidVideoEncoder
import com.clipcraft.app.export.ExportController
import com.clipcraft.app.export.MoviesPublisher
import com.clipcraft.app.export.buildTimelineWithMusic
import com.clipcraft.app.export.decodeMusic
import com.clipcraft.app.project.ProjectEditor
import com.clipcraft.app.project.ProjectStore
import com.clipcraft.app.project.ProjectVoices
import com.clipcraft.app.ui.DiagnosticsScreen
import com.clipcraft.app.ui.ProjectScreen
import com.clipcraft.app.ui.VoiceLabScreen
import com.clipcraft.app.ui.VoiceLabStatus
import com.clipcraft.app.ui.VoiceLabViewModel
import com.clipcraft.app.voice.AndroidVoiceEngine
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var engine: AndroidVoiceEngine
    private lateinit var voiceLab: VoiceLabViewModel
    private lateinit var editor: ProjectEditor
    private lateinit var voices: ProjectVoices
    private lateinit var exporter: ExportController
    private var player: MediaPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = AndroidVoiceEngine(this)
        val dir = File(filesDir, "voice")
        voiceLab = VoiceLabViewModel(engine, dir, cacheDir, ::playFile)
        editor = ProjectEditor(
            ProjectStore(File(filesDir, "projects")),
            File(filesDir, "images"),
        )
        voices = ProjectVoices(editor, engine, File(filesDir, "audio"))
        val mainHandler = Handler(Looper.getMainLooper())
        val publisher = MoviesPublisher(this)
        exporter = ExportController(
            editor,
            AndroidVideoEncoder(),
            File(cacheDir, "export"),
            publish = { publisher.publish(it) },
            background = { task -> Thread { task() }.start() },
            main = { task -> mainHandler.post { task() } },
            timelineOf = { p -> buildTimelineWithMusic(p, ::decodeMusic) },
        )
        setContent {
            MaterialTheme {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Top,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(AppInfo.NAME, style = MaterialTheme.typography.headlineLarge)
                    Spacer(Modifier.height(24.dp))
                    ProjectScreen(
                        editor,
                        { redo -> makeVoices(redo) },
                        { exporter.export() },
                    )
                    Spacer(Modifier.height(32.dp))
                    VoiceLabScreen(voiceLab)
                    Spacer(Modifier.height(32.dp))
                    Text("Diagnostics", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    DiagnosticsScreen(engine, dir)
                }
            }
        }
    }

    private fun makeVoices(redo: Boolean) {
        val st = voiceLab.state
        val v = st.selected
        if (v == null) {
            editor.showMessage("No voice selected. See Voice Lab below.")
        } else if (st.status is VoiceLabStatus.Working) {
            editor.showMessage("Voice Lab is busy. Wait, then try again.")
        } else {
            voices.makeAll(v, st.speed, st.pitch, redo)
        }
    }

    private fun playFile(file: File) {
        player?.release()
        player = null
        try {
            val p = MediaPlayer()
            p.setDataSource(file.absolutePath)
            p.setOnCompletionListener {
                it.release()
                if (player === it) player = null
            }
            p.prepare()
            p.start()
            player = p
        } catch (e: Exception) {
            player?.release()
            player = null
        }
    }

    override fun onDestroy() {
        player?.release()
        player = null
        engine.close()
        super.onDestroy()
    }
}
