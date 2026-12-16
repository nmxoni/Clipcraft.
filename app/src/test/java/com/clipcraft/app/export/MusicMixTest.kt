package com.clipcraft.app.export

import com.clipcraft.app.project.Project
import com.clipcraft.app.project.SceneItem
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private fun shorts(n: Int, v: Int) = ShortArray(n) { v.toShort() }

private fun wavFile(rate: Int, samples: ShortArray): ByteArray {
    val out = ByteArrayOutputStream()
    fun i32(v: Int) {
        out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
        out.write((v shr 16) and 0xFF); out.write((v shr 24) and 0xFF)
    }
    fun i16(v: Int) {
        out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
    }
    out.write("RIFF".toByteArray()); i32(36 + samples.size * 2); out.write("WAVE".toByteArray())
    out.write("fmt ".toByteArray()); i32(16); i16(1); i16(1); i32(rate)
    i32(rate * 2); i16(2); i16(16)
    out.write("data".toByteArray()); i32(samples.size * 2)
    for (s in samples) i16(s.toInt())
    return out.toByteArray()
}

class MusicMixTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun noMusicReturnsVoiceUnchanged() {
        val v = shorts(100, 5)
        assertArrayEquals(v, mixMusic(v, ShortArray(0), 25))
    }

    @Test
    fun zeroVolumeReturnsVoiceUnchanged() {
        val v = shorts(100, 5)
        assertArrayEquals(v, mixMusic(v, shorts(10, 1000), 0))
    }

    @Test
    fun emptyVoiceReturnsEmpty() {
        assertEquals(0, mixMusic(ShortArray(0), shorts(10, 100), 50).size)
    }

    @Test
    fun volumeScalesMusic() {
        val out = mixMusic(shorts(1000, 0), shorts(10, 10000), 50, fadeMs = 0)
        assertTrue(out.all { it.toInt() == 5000 })
    }

    @Test
    fun voiceAndMusicAreAdded() {
        val out = mixMusic(shorts(500, 2000), shorts(10, 4000), 25, fadeMs = 0)
        assertTrue(out.all { it.toInt() == 3000 })
    }

    @Test
    fun sumIsClampedAtBothEnds() {
        val hi = mixMusic(shorts(10, 30000), shorts(10, 30000), 100, fadeMs = 0)
        assertTrue(hi.all { it.toInt() == 32767 })
        val lo = mixMusic(shorts(10, -30000), shorts(10, -30000), 100, fadeMs = 0)
        assertTrue(lo.all { it.toInt() == -32768 })
    }

    @Test
    fun shortMusicLoops() {
        val out = mixMusic(shorts(7, 0), shortArrayOf(100, 200, 300), 100, fadeMs = 0)
        assertEquals(listOf<Short>(100, 200, 300, 100, 200, 300, 100), out.toList())
    }

    @Test
    fun fadeOutEndsQuietAndNeverRises() {
        val out = mixMusic(shorts(3000, 0), shorts(50, 10000), 100, fadeMs = 1000, rate = 1000)
        assertTrue((0 until 2000).all { out[it].toInt() == 10000 })
        assertTrue(out[2999] < 20)
        for (i in 2001 until 3000) assertTrue(out[i] <= out[i - 1])
    }

    @Test
    fun fadeIsAtMostHalfTheClip() {
        val out = mixMusic(shorts(1000, 0), shorts(50, 10000), 100, fadeMs = 5000, rate = 1000)
        assertEquals(10000, out[0].toInt())
        assertEquals(10000, out[499].toInt())
        assertTrue(out[999] < 100)
    }

    @Test
    fun inputsAreNotModified() {
        val v = shorts(100, 7)
        val m = shorts(10, 9)
        mixMusic(v, m, 100)
        assertTrue(v.all { it.toInt() == 7 })
        assertTrue(m.all { it.toInt() == 9 })
    }

    private fun project(music: String?, pct: Int = 100): Project {
        val f = tmp.newFile("v.wav")
        f.writeBytes(wavFile(EXPORT_RATE, shorts(EXPORT_RATE, 1000)))
        return Project(
            "P",
            listOf(SceneItem(0, "t", "/i.jpg", f.path, 1000)),
            musicPath = music,
            musicVolumePct = pct,
        )
    }

    @Test
    fun timelineWithoutMusicIsTheBaseTimeline() {
        val p = project(null)
        val base = buildTimeline(p)
        val t = buildTimelineWithMusic(p) { _, _ -> throw AssertionError("must not decode") }
        assertArrayEquals(base.audio, t.audio)
        assertEquals(base.sceneUs, t.sceneUs)
    }

    @Test
    fun timelineMixesMusicIntoVoice() {
        val p = project("/m.mp3")
        val base = buildTimeline(p)
        val t = buildTimelineWithMusic(p) { _, _ -> Wav(EXPORT_RATE, 1, shorts(1000, 2000)) }
        assertEquals(base.audio.size, t.audio.size)
        assertEquals(base.sceneUs, t.sceneUs)
        assertEquals(3000, t.audio[0].toInt())
    }

    @Test
    fun decoderIsAskedForExactlyTheVideoLength() {
        val p = project("/m.mp3")
        var asked = -1L
        buildTimelineWithMusic(p) { _, ms ->
            asked = ms
            Wav(EXPORT_RATE, 1, shorts(100, 1))
        }
        assertEquals(1500L, asked)
    }

    @Test
    fun unreadableMusicThrowsExportError() {
        val p = project("/m.mp3")
        assertThrows(ExportError::class.java) { buildTimelineWithMusic(p) { _, _ -> null } }
    }

    @Test
    fun emptyMusicThrowsExportError() {
        val p = project("/m.mp3")
        assertThrows(ExportError::class.java) {
            buildTimelineWithMusic(p) { _, _ -> Wav(EXPORT_RATE, 1, ShortArray(0)) }
        }
    }

    @Test
    fun stereoMusicAtOtherRateIsMixed() {
        val p = project("/m.mp3")
        val base = buildTimeline(p)
        val stereo = shorts(48000 * 2, 2000)
        val t = buildTimelineWithMusic(p) { _, _ -> Wav(48000, 2, stereo) }
        assertEquals(base.audio.size, t.audio.size)
        assertEquals(3000, t.audio[0].toInt())
    }
}
