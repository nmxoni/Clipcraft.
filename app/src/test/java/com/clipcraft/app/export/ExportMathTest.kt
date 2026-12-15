package com.clipcraft.app.export

import com.clipcraft.app.project.Project
import com.clipcraft.app.project.SceneItem
import com.clipcraft.app.project.projectFromText
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private fun wavBytes(
    rate: Int,
    channels: Int,
    samples: ShortArray,
    bits: Int = 16,
    dataSize: Int? = null,
): ByteArray {
    val data = ByteArray(samples.size * 2)
    for (i in samples.indices) {
        data[i * 2] = (samples[i].toInt() and 0xFF).toByte()
        data[i * 2 + 1] = ((samples[i].toInt() shr 8) and 0xFF).toByte()
    }
    val out = ByteArrayOutputStream()
    fun i32(v: Int) {
        out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
        out.write((v shr 16) and 0xFF); out.write((v shr 24) and 0xFF)
    }
    fun i16(v: Int) {
        out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
    }
    out.write("RIFF".toByteArray()); i32(36 + data.size); out.write("WAVE".toByteArray())
    out.write("fmt ".toByteArray()); i32(16); i16(1); i16(channels); i32(rate)
    i32(rate * channels * 2); i16(channels * 2); i16(bits)
    out.write("data".toByteArray()); i32(dataSize ?: data.size); out.write(data)
    return out.toByteArray()
}

class ExportMathTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun projectWith(vararg audios: Pair<ByteArray, Long>): Project {
        val scenes = audios.mapIndexed { i, (bytes, ms) ->
            val f = tmp.newFile("a$i.wav")
            f.writeBytes(bytes)
            SceneItem(i, "t$i", "/img$i.jpg", f.path, ms)
        }
        return Project("P", scenes)
    }

    @Test
    fun parseValidMonoWav() {
        val w = parseWav(wavBytes(22050, 1, shortArrayOf(1, -2, 300)))!!
        assertEquals(22050, w.sampleRate)
        assertEquals(1, w.channels)
        assertEquals(listOf<Short>(1, -2, 300), w.samples.toList())
    }

    @Test
    fun stereoBecomesMonoByAverage() {
        val w = parseWav(wavBytes(44100, 2, shortArrayOf(1, 2, 3, 4)))!!
        assertEquals(2, w.channels)
        assertEquals(listOf<Short>(1, 3), toMono(w).toList())
    }

    @Test
    fun wrongDataSizeInHeaderStillReadsAll() {
        val w = parseWav(wavBytes(22050, 1, shortArrayOf(5, 6, 7), dataSize = 0))!!
        assertEquals(listOf<Short>(5, 6, 7), w.samples.toList())
    }

    @Test
    fun junkAndEmptyGiveNull() {
        assertNull(parseWav("hello world!".toByteArray()))
        assertNull(parseWav(ByteArray(0)))
    }

    @Test
    fun eightBitWavIsRejected() {
        assertNull(parseWav(wavBytes(22050, 1, shortArrayOf(1, 2), bits = 8)))
    }

    @Test
    fun resampleDoublesLength() {
        assertEquals(88200, resample(ShortArray(44100), 22050, 44100).size)
    }

    @Test
    fun resampleSameRateKeepsData() {
        val src = shortArrayOf(1, 2, 3)
        assertEquals(src.toList(), resample(src, 44100, 44100).toList())
    }

    @Test
    fun resampleEmptyIsEmpty() {
        assertEquals(0, resample(ShortArray(0), 22050, 44100).size)
    }

    @Test
    fun timelinePadsShortSceneAndConvertsRate() {
        val p = projectWith(
            wavBytes(22050, 1, ShortArray(44100)) to 2000L,
            wavBytes(44100, 1, ShortArray(44100)) to 1000L,
        )
        val t = buildTimeline(p)
        assertEquals(154350, t.audio.size)
        assertEquals(listOf(2_000_000L, 1_500_000L), t.sceneUs)
    }

    @Test
    fun timelineFollowsAudioWhenLongerThanStoredLength() {
        val p = projectWith(wavBytes(44100, 1, ShortArray(88200)) to 1600L)
        val t = buildTimeline(p)
        assertEquals(88200, t.audio.size)
        assertEquals(listOf(2_000_000L), t.sceneUs)
    }

    @Test
    fun missingVoiceFileThrows() {
        val p = Project("P", listOf(SceneItem(0, "t", "/i.jpg", "/no/such.wav", 2000)))
        val e = assertThrows(ExportError::class.java) { buildTimeline(p) }
        assertTrue(e.message!!.contains("Scene 1"))
    }

    @Test
    fun notReadyProjectThrows() {
        assertThrows(ExportError::class.java) { buildTimeline(projectFromText("P", "One.")) }
    }

    @Test
    fun tooLongProjectThrows() {
        val p = Project("P", listOf(SceneItem(0, "t", "/i.jpg", "/a.wav", 6 * 60 * 1000L)))
        assertThrows(ExportError::class.java) { buildTimeline(p) }
    }

    @Test
    fun frameCountsAndTimes() {
        assertEquals(15, framesFor(1_500_000L, 10))
        assertEquals(20, framesFor(2_000_000L, 10))
        assertEquals(1, framesFor(100_000L, 10))
        assertEquals(1, framesFor(0L, 10))
        assertEquals(0L, framePtsUs(0, 10))
        assertEquals(300_000L, framePtsUs(3, 10))
    }

    @Test
    fun coverCropWideSource() {
        assertEquals(listOf(219, 0, 781, 1000), coverRect(1000, 1000, 720, 1280).toList())
    }

    @Test
    fun coverCropTallSource() {
        assertEquals(listOf(0, 556, 500, 1444), coverRect(500, 2000, 720, 1280).toList())
    }

    @Test
    fun coverCropSameShapeKeepsAll() {
        assertEquals(listOf(0, 0, 720, 1280), coverRect(720, 1280, 720, 1280).toList())
    }

    @Test
    fun blackAndWhiteToYuv() {
        val black = argbToYuv420(IntArray(4) { 0xFF000000.toInt() }, 2, 2)
        assertEquals(16, black.y[0].toInt() and 0xFF)
        assertEquals(128, black.u[0].toInt() and 0xFF)
        assertEquals(128, black.v[0].toInt() and 0xFF)
        val white = argbToYuv420(IntArray(4) { 0xFFFFFFFF.toInt() }, 2, 2)
        assertEquals(235, white.y[0].toInt() and 0xFF)
        assertEquals(128, white.u[0].toInt() and 0xFF)
        assertEquals(128, white.v[0].toInt() and 0xFF)
    }

    @Test
    fun redToYuv() {
        val red = argbToYuv420(IntArray(4) { 0xFFFF0000.toInt() }, 2, 2)
        assertEquals(82, red.y[3].toInt() and 0xFF)
        assertEquals(90, red.u[0].toInt() and 0xFF)
        assertEquals(240, red.v[0].toInt() and 0xFF)
    }

    @Test
    fun yuvSizesMatchPicture() {
        val yuv = argbToYuv420(IntArray(8 * 4), 8, 4)
        assertEquals(32, yuv.y.size)
        assertEquals(8, yuv.u.size)
        assertEquals(8, yuv.v.size)
    }
}
