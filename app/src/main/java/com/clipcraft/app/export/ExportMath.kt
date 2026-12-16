package com.clipcraft.app.export

import com.clipcraft.app.project.Project
import com.clipcraft.app.project.durationMs
import com.clipcraft.app.project.isReadyToExport
import com.clipcraft.app.project.missing
import java.io.File
import java.io.IOException

const val EXPORT_RATE = 44100
const val EXPORT_FPS = 10
const val EXPORT_WIDTH = 720
const val EXPORT_HEIGHT = 1280
const val MAX_EXPORT_MS = 5 * 60 * 1000L

class ExportError(message: String) : Exception(message)

class Wav(val sampleRate: Int, val channels: Int, val samples: ShortArray)

class Timeline(val audio: ShortArray, val sceneUs: List<Long>)

class Yuv(val y: ByteArray, val u: ByteArray, val v: ByteArray)

private fun le16(b: ByteArray, o: Int): Int =
    (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

private fun le32(b: ByteArray, o: Int): Int = le16(b, o) or (le16(b, o + 2) shl 16)

fun parseWav(b: ByteArray): Wav? {
    if (b.size < 12) return null
    if (String(b, 0, 4, Charsets.US_ASCII) != "RIFF") return null
    if (String(b, 8, 4, Charsets.US_ASCII) != "WAVE") return null
    var pos = 12
    var rate = 0
    var channels = 0
    var fmtOk = false
    while (pos + 8 <= b.size) {
        val id = String(b, pos, 4, Charsets.US_ASCII)
        val size = le32(b, pos + 4)
        val body = pos + 8
        if (id == "fmt ") {
            if (size < 16 || body + 16 > b.size) return null
            val tag = le16(b, body)
            channels = le16(b, body + 2)
            rate = le32(b, body + 4)
            val bits = le16(b, body + 14)
            fmtOk = (tag == 1 || tag == 0xFFFE) && bits == 16 &&
                channels in 1..2 && rate > 0
        } else if (id == "data") {
            if (!fmtOk) return null
            val remaining = b.size - body
            val len = if (size <= 0 || size > remaining) remaining else size
            val n = (len / (2 * channels)) * channels
            val out = ShortArray(n) { le16(b, body + it * 2).toShort() }
            return Wav(rate, channels, out)
        }
        if (size < 0 || size > b.size - body) return null
        pos = body + size + (size and 1)
    }
    return null
}

fun toMono(w: Wav): ShortArray {
    if (w.channels == 1) return w.samples
    val n = w.samples.size / w.channels
    return ShortArray(n) { ((w.samples[it * 2] + w.samples[it * 2 + 1]) / 2).toShort() }
}

fun resample(src: ShortArray, from: Int, to: Int): ShortArray {
    if (src.isEmpty() || from == to) return src
    val n = (src.size.toLong() * to / from).toInt()
    val last = src.size - 1
    return ShortArray(n) { i ->
        val pos = i.toDouble() * from / to
        val i0 = pos.toInt().coerceAtMost(last)
        val i1 = (i0 + 1).coerceAtMost(last)
        val f = pos - i0
        (src[i0] + (src[i1] - src[i0]) * f).toInt().toShort()
    }
}

private fun readWav(path: String): Wav? =
    try {
        parseWav(File(path).readBytes())
    } catch (e: IOException) {
        null
    }

fun buildTimeline(project: Project): Timeline {
    if (!project.isReadyToExport()) {
        throw ExportError("Project is not ready. ${project.missing().firstOrNull() ?: ""}".trim())
    }
    val totalMs = project.scenes.sumOf { it.durationMs() }
    if (totalMs > MAX_EXPORT_MS) throw ExportError("Video is longer than 5 minutes.")
    val parts = ArrayList<ShortArray>()
    val sceneUs = ArrayList<Long>()
    for (s in project.scenes) {
        val wav = readWav(s.audioPath ?: "")
            ?: throw ExportError("Scene ${s.index + 1}: cannot read voice file.")
        val pcm = resample(toMono(wav), wav.sampleRate, EXPORT_RATE)
        val want = (s.durationMs() * EXPORT_RATE / 1000).toInt()
        val n = maxOf(pcm.size, want)
        parts.add(if (pcm.size == n) pcm else pcm.copyOf(n))
        sceneUs.add(n.toLong() * 1_000_000L / EXPORT_RATE)
    }
    var size = 0
    for (p in parts) size += p.size
    val audio = ShortArray(size)
    var off = 0
    for (p in parts) {
        p.copyInto(audio, off)
        off += p.size
    }
    return Timeline(audio, sceneUs)
}

fun framesFor(durationUs: Long, fps: Int = EXPORT_FPS): Int =
    maxOf(1, ((durationUs * fps + 500_000L) / 1_000_000L).toInt())

fun framePtsUs(index: Long, fps: Int = EXPORT_FPS): Long = index * 1_000_000L / fps

/** Part of the source picture [left, top, right, bottom] that fills the whole target. */
fun coverRect(srcW: Int, srcH: Int, dstW: Int, dstH: Int): IntArray =
    if (srcW.toLong() * dstH > srcH.toLong() * dstW) {
        val cw = (srcH.toLong() * dstW / dstH).toInt()
        val l = (srcW - cw) / 2
        intArrayOf(l, 0, l + cw, srcH)
    } else {
        val ch = (srcW.toLong() * dstH / dstW).toInt()
        val t = (srcH - ch) / 2
        intArrayOf(0, t, srcW, t + ch)
    }

private fun clampByte(v: Int): Byte = v.coerceIn(0, 255).toByte()

/** Width and height must be even. */
fun argbToYuv420(argb: IntArray, w: Int, h: Int): Yuv {
    val y = ByteArray(w * h)
    val cw = w / 2
    val u = ByteArray(cw * (h / 2))
    val v = ByteArray(cw * (h / 2))
    for (j in 0 until h) {
        for (i in 0 until w) {
            val c = argb[j * w + i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            y[j * w + i] = clampByte(((66 * r + 129 * g + 25 * b + 128) shr 8) + 16)
        }
    }
    for (j in 0 until h / 2) {
        for (i in 0 until cw) {
            var su = 0
            var sv = 0
            for (dy in 0..1) {
                for (dx in 0..1) {
                    val c = argb[(2 * j + dy) * w + 2 * i + dx]
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    su += ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    sv += ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                }
            }
            u[j * cw + i] = clampByte((su + 2) / 4)
            v[j * cw + i] = clampByte((sv + 2) / 4)
        }
    }
    return Yuv(y, u, v)
}

/**
 * Mixes looping [music] under [voice]. Music is scaled by [volumePct] and fades out over the
 * last [fadeMs] (never more than half the clip). Result is clamped to 16-bit.
 */
fun mixMusic(
    voice: ShortArray,
    music: ShortArray,
    volumePct: Int,
    fadeMs: Int = 2000,
    rate: Int = EXPORT_RATE,
): ShortArray {
    val vol = volumePct.coerceIn(0, 100)
    if (music.isEmpty() || vol == 0 || voice.isEmpty()) return voice.copyOf()
    val n = voice.size
    val fade = minOf((fadeMs.toLong() * rate / 1000).toInt(), n / 2)
    val out = ShortArray(n)
    for (i in 0 until n) {
        var m = music[i % music.size] * vol / 100f
        if (fade > 0 && i >= n - fade) m *= (n - 1 - i).toFloat() / fade
        val sum = voice[i] + m.toInt()
        out[i] = sum.coerceIn(-32768, 32767).toShort()
    }
    return out
}

/** Like [buildTimeline] but mixes the project's music under the voice, if it has any. */
fun buildTimelineWithMusic(project: Project, decodeMusic: (String, Long) -> Wav?): Timeline {
    val base = buildTimeline(project)
    val path = project.musicPath ?: return base
    if (project.musicVolumePct <= 0) return base
    val ms = base.audio.size.toLong() * 1000L / EXPORT_RATE
    val wav = decodeMusic(path, ms) ?: throw ExportError("Cannot read music file.")
    val pcm = resample(toMono(wav), wav.sampleRate, EXPORT_RATE)
    if (pcm.isEmpty()) throw ExportError("Cannot read music file.")
    return Timeline(mixMusic(base.audio, pcm, project.musicVolumePct), base.sceneUs)
}
