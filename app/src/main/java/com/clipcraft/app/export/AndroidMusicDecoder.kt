package com.clipcraft.app.export

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.nio.ByteOrder

/** Decodes an audio file (mp3, m4a, ogg, wav...) to 16-bit PCM, stopping after [maxMs]. Null on failure. */
fun decodeMusic(path: String, maxMs: Long): Wav? {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(path)
        var track = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                track = i
                format = f
                break
            }
        }
        if (track < 0 || format == null) return null
        extractor.selectTrack(track)
        val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val c = MediaCodec.createDecoderByType(mime)
        codec = c
        c.configure(format, null, null, 0)
        c.start()

        val out = ArrayList<ShortArray>()
        var total = 0L
        var inputDone = false
        var outputDone = false
        val info = MediaCodec.BufferInfo()
        var idleLoops = 0
        while (!outputDone) {
            if (!inputDone) {
                val ii = c.dequeueInputBuffer(10_000)
                if (ii >= 0) {
                    val buf = c.getInputBuffer(ii)!!
                    val n = extractor.readSampleData(buf, 0)
                    if (n < 0) {
                        c.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        c.queueInputBuffer(ii, 0, n, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val oi = c.dequeueOutputBuffer(info, 10_000)
            when {
                oi >= 0 -> {
                    idleLoops = 0
                    val buf = c.getOutputBuffer(oi)!!
                    buf.position(info.offset)
                    buf.limit(info.offset + info.size)
                    val sb = buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val arr = ShortArray(sb.remaining())
                    sb.get(arr)
                    out.add(arr)
                    total += arr.size
                    c.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    if (total.toDouble() / (rate.toDouble() * channels) * 1000.0 >= maxMs) {
                        outputDone = true
                    }
                }
                oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val nf = c.outputFormat
                    rate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    if (nf.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        nf.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT
                    ) return null
                }
                else -> if (++idleLoops > 500) return null
            }
        }
        val all = ShortArray(total.toInt())
        var off = 0
        for (a in out) {
            a.copyInto(all, off)
            off += a.size
        }
        if (all.isEmpty() || channels < 1 || rate < 1) return null
        return Wav(rate, channels, all)
    } catch (e: Exception) {
        return null
    } finally {
        try { codec?.stop() } catch (e: Exception) { }
        try { codec?.release() } catch (e: Exception) { }
        extractor.release()
    }
}
