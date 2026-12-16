package com.clipcraft.app.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import com.clipcraft.app.project.Project
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

private class Pending(val isVideo: Boolean, val data: ByteArray, val info: MediaCodec.BufferInfo)

private class Sink(val muxer: MediaMuxer) {
    var vTrack = -1
    var aTrack = -1
    var started = false
    private val pending = ArrayList<Pending>()

    fun trackReady(isVideo: Boolean, format: MediaFormat) {
        val t = muxer.addTrack(format)
        if (isVideo) vTrack = t else aTrack = t
        if (vTrack >= 0 && aTrack >= 0) {
            muxer.start()
            started = true
            for (p in pending) {
                val track = if (p.isVideo) vTrack else aTrack
                muxer.writeSampleData(track, ByteBuffer.wrap(p.data), p.info)
            }
            pending.clear()
        }
    }

    fun sample(isVideo: Boolean, buf: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (started) {
            muxer.writeSampleData(if (isVideo) vTrack else aTrack, buf, info)
        } else {
            val data = ByteArray(info.size)
            buf.get(data)
            val copy = MediaCodec.BufferInfo()
            copy.set(0, info.size, info.presentationTimeUs, info.flags)
            pending.add(Pending(isVideo, data, copy))
        }
    }
}

class AndroidVideoEncoder : VideoEncoder {

    override fun encode(
        project: Project,
        timeline: Timeline,
        out: File,
        onProgress: (Int) -> Unit,
    ) {
        out.parentFile?.mkdirs()
        if (out.exists()) out.delete()
        val scenes = project.scenes
        val ends = LongArray(scenes.size)
        var acc = 0L
        for (i in scenes.indices) {
            acc += timeline.sceneUs[i]
            ends[i] = acc
        }
        val totalFrames = framesFor(acc)
        val audio = timeline.audio

        val videoFormat = MediaFormat.createVideoFormat(
            MediaFormat.MIMETYPE_VIDEO_AVC, EXPORT_WIDTH, EXPORT_HEIGHT,
        ).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            )
            setInteger(MediaFormat.KEY_BIT_RATE, 2_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, EXPORT_FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val audioFormat = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC, EXPORT_RATE, 1,
        ).apply {
            setInteger(
                MediaFormat.KEY_AAC_PROFILE,
                MediaCodecInfo.CodecProfileLevel.AACObjectLC,
            )
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }

        val v = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var a: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var sink: Sink? = null
        var stopped = false
        try {
            v.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            v.start()
            val ac = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            a = ac
            ac.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            ac.start()
            val mx = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mx
            val sk = Sink(mx)
            sink = sk

            val vInfo = MediaCodec.BufferInfo()
            val aInfo = MediaCodec.BufferInfo()
            var frame = 0
            var sceneIdx = 0
            var loadedScene = -1
            var yuv: Yuv? = null
            var audioPos = 0
            var vEosSent = false
            var aEosSent = false
            var vDone = false
            var aDone = false
            var lastPct = -1
            var idleMs = 0

            while (!(vDone && aDone)) {
                var progress = false

                if (!vEosSent) {
                    val idx = v.dequeueInputBuffer(0)
                    if (idx >= 0) {
                        val pts = framePtsUs(frame.toLong())
                        if (frame >= totalFrames) {
                            v.queueInputBuffer(
                                idx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            vEosSent = true
                        } else {
                            while (sceneIdx < scenes.size - 1 && pts >= ends[sceneIdx]) sceneIdx++
                            if (loadedScene != sceneIdx) {
                                yuv = loadSceneYuv(
                                    scenes[sceneIdx].imagePath ?: "",
                                    sceneIdx + 1,
                                    if (project.captionsOn) scenes[sceneIdx].text else null,
                                )
                                loadedScene = sceneIdx
                            }
                            val cur = yuv ?: throw ExportError("No picture for scene.")
                            val img = v.getInputImage(idx)
                                ?: throw ExportError("Video encoder gave no image buffer.")
                            fillImage(img, cur)
                            v.queueInputBuffer(
                                idx, 0, EXPORT_WIDTH * EXPORT_HEIGHT * 3 / 2, pts, 0,
                            )
                            frame++
                            val pct = frame * 100 / totalFrames
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                        progress = true
                    }
                }

                if (!aEosSent) {
                    val idx = ac.dequeueInputBuffer(0)
                    if (idx >= 0) {
                        val ptsUs = audioPos.toLong() * 1_000_000L / EXPORT_RATE
                        if (audioPos >= audio.size) {
                            ac.queueInputBuffer(
                                idx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            aEosSent = true
                        } else {
                            val buf = ac.getInputBuffer(idx)
                                ?: throw ExportError("Audio encoder gave no buffer.")
                            buf.clear()
                            buf.order(ByteOrder.LITTLE_ENDIAN)
                            val n = minOf(audio.size - audioPos, buf.capacity() / 2, 4096)
                            buf.asShortBuffer().put(audio, audioPos, n)
                            ac.queueInputBuffer(idx, 0, n * 2, ptsUs, 0)
                            audioPos += n
                        }
                        progress = true
                    }
                }

                if (!vDone) {
                    val r = drain(v, true, sk, vInfo)
                    if (r > 0) progress = true
                    if (r == 2) vDone = true
                }
                if (!aDone) {
                    val r = drain(ac, false, sk, aInfo)
                    if (r > 0) progress = true
                    if (r == 2) aDone = true
                }

                if (progress) {
                    idleMs = 0
                } else {
                    Thread.sleep(5)
                    idleMs += 5
                    if (idleMs > 30_000) throw ExportError("Video encoder is stuck. Try again.")
                }
            }

            if (!sk.started) throw ExportError("Video encoder made no output.")
            mx.stop()
            stopped = true
            onProgress(100)
        } finally {
            try { v.stop() } catch (e: Exception) { }
            try { v.release() } catch (e: Exception) { }
            a?.let {
                try { it.stop() } catch (e: Exception) { }
                try { it.release() } catch (e: Exception) { }
            }
            val sk = sink
            if (sk != null && sk.started && !stopped) {
                try { sk.muxer.stop() } catch (e: Exception) { }
            }
            try { muxer?.release() } catch (e: Exception) { }
        }
    }

    /** Returns 0 = nothing, 1 = some progress, 2 = end of stream reached. */
    private fun drain(
        codec: MediaCodec,
        isVideo: Boolean,
        sink: Sink,
        info: MediaCodec.BufferInfo,
    ): Int {
        var result = 0
        while (true) {
            val idx = codec.dequeueOutputBuffer(info, 0)
            if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) return result
            if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                sink.trackReady(isVideo, codec.outputFormat)
                result = 1
                continue
            }
            if (idx < 0) continue
            val buf = codec.getOutputBuffer(idx)
            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
            if (info.size > 0 && buf != null) {
                buf.position(info.offset)
                buf.limit(info.offset + info.size)
                sink.sample(isVideo, buf, info)
            }
            val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            codec.releaseOutputBuffer(idx, false)
            result = 1
            if (eos) return 2
        }
    }

    private fun fillImage(img: Image, yuv: Yuv) {
        val planes = img.planes
        fillPlane(planes[0], yuv.y, EXPORT_WIDTH, EXPORT_HEIGHT)
        fillPlane(planes[1], yuv.u, EXPORT_WIDTH / 2, EXPORT_HEIGHT / 2)
        fillPlane(planes[2], yuv.v, EXPORT_WIDTH / 2, EXPORT_HEIGHT / 2)
    }

    private fun fillPlane(p: Image.Plane, src: ByteArray, w: Int, h: Int) {
        val buf = p.buffer
        val rowStride = p.rowStride
        val px = p.pixelStride
        if (px == 1) {
            for (row in 0 until h) {
                buf.position(row * rowStride)
                buf.put(src, row * w, w)
            }
        } else {
            for (row in 0 until h) {
                for (col in 0 until w) {
                    buf.put(row * rowStride + col * px, src[row * w + col])
                }
            }
        }
    }

    private fun rotationOf(path: String): Int =
        try {
            when (
                ExifInterface(path).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            ) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (e: Exception) {
            0
        }

    private fun loadSceneYuv(path: String, sceneNo: Int, caption: String?): Yuv {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw ExportError("Scene $sceneNo: cannot read picture.")
        }
        val small = minOf(bounds.outWidth, bounds.outHeight)
        val big = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (small / (sample * 2) >= EXPORT_WIDTH && big / (sample * 2) >= EXPORT_HEIGHT) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = BitmapFactory.decodeFile(path, opts)
            ?: throw ExportError("Scene $sceneNo: cannot read picture.")
        val rot = rotationOf(path)
        if (rot != 0) {
            val m = Matrix().apply { postRotate(rot.toFloat()) }
            val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (r !== bmp) bmp.recycle()
            bmp = r
        }
        val target = Bitmap.createBitmap(EXPORT_WIDTH, EXPORT_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(target)
        canvas.drawColor(Color.BLACK)
        val cr = coverRect(bmp.width, bmp.height, EXPORT_WIDTH, EXPORT_HEIGHT)
        canvas.drawBitmap(
            bmp,
            Rect(cr[0], cr[1], cr[2], cr[3]),
            Rect(0, 0, EXPORT_WIDTH, EXPORT_HEIGHT),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        bmp.recycle()
        if (!caption.isNullOrBlank()) drawCaption(canvas, caption)
        val px = IntArray(EXPORT_WIDTH * EXPORT_HEIGHT)
        target.getPixels(px, 0, EXPORT_WIDTH, 0, 0, EXPORT_WIDTH, EXPORT_HEIGHT)
        target.recycle()
        return argbToYuv420(px, EXPORT_WIDTH, EXPORT_HEIGHT)
    }

    private fun drawCaption(canvas: Canvas, text: String) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val maxWidth = (EXPORT_WIDTH - 2 * CAPTION_MARGIN_X).toFloat()
        val layout = fitCaption(text.trim(), maxWidth, CAPTION_MAX_LINES, CAPTION_SIZES) { str, size ->
            paint.textSize = size
            paint.measureText(str)
        }
        if (layout.lines.isEmpty()) return
        paint.textSize = layout.textSize
        val pitch = layout.textSize * 1.3f
        val top = captionBoxTop(
            EXPORT_HEIGHT, layout.lines.size, pitch, CAPTION_BOTTOM_MARGIN, CAPTION_PAD,
        )
        val boxPaint = Paint().apply { color = Color.argb(150, 0, 0, 0) }
        canvas.drawRect(
            0f, top.toFloat(), EXPORT_WIDTH.toFloat(), (EXPORT_HEIGHT - CAPTION_BOTTOM_MARGIN).toFloat(),
            boxPaint,
        )
        paint.textAlign = Paint.Align.CENTER
        val baseShift = pitch / 2f + (paint.descent() + paint.ascent()) / -2f
        for ((i, line) in layout.lines.withIndex()) {
            val y = top + CAPTION_PAD + i * pitch + baseShift
            canvas.drawText(line, EXPORT_WIDTH / 2f, y, paint)
        }
    }
}
